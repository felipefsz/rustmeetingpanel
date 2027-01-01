package com.example

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.example.core.RemoteState
import com.example.ui.remote.HistoryExportLabels
import com.example.ui.remote.HistorySource
import com.example.ui.remote.HistoryStatusFilter
import com.example.ui.remote.LocalMeetingHistoryStore
import com.example.ui.remote.MeetingHistoryEntry
import com.example.ui.remote.MeetingHistoryItem
import com.example.ui.remote.MeetingHistorySheet
import com.example.ui.remote.PacingTone
import com.example.ui.remote.buildHistorySummaryText
import com.example.ui.remote.buildLocalHistoryEntry
import com.example.ui.remote.buildPacingTrendPoints
import com.example.ui.remote.computePacingDelta
import com.example.ui.remote.computePacingSummary
import com.example.ui.remote.computeTopBehindParts
import com.example.ui.remote.filterHistoryEntries
import com.example.ui.remote.formatCompactDuration
import com.example.ui.remote.formatSignedDelta
import com.example.ui.remote.mergeHistoryEntries
import com.example.ui.remote.parseHistoryResponseJson
import com.example.ui.remote.estimateHistoryPdfPages
import com.example.ui.remote.parseLocalHistory
import com.example.ui.remote.serializeLocalHistory
import com.example.ui.remote.LocalMeetingHistoryObserver
import com.example.ui.remote.writeHistoryExportToCache
import com.example.ui.remote.writeReportPdfToCache
import com.example.ui.remote.HistoryCsvLabels
import com.example.ui.remote.buildHistoryCsv
import com.example.ui.remote.escapeCsvCell
import com.example.ui.theme.MeetingPanelTheme
import com.example.ui.theme.PanelMotion
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MeetingHistoryTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun pacingDeltaRespectsToleranceAndUnknownValues() {
    val onTrack = computePacingDelta(plannedSeconds = 600, actualSeconds = 620, toleranceSeconds = 30)
    assertEquals(PacingTone.ON_TRACK, onTrack.tone)
    assertEquals(20, onTrack.deltaSeconds)

    val ahead = computePacingDelta(plannedSeconds = 600, actualSeconds = 520, toleranceSeconds = 30)
    assertEquals(PacingTone.AHEAD, ahead.tone)
    assertEquals(-80, ahead.deltaSeconds)

    val behind = computePacingDelta(plannedSeconds = 600, actualSeconds = 700, toleranceSeconds = 30)
    assertEquals(PacingTone.BEHIND, behind.tone)
    assertEquals(100, behind.deltaSeconds)

    val unknown = computePacingDelta(plannedSeconds = 0, actualSeconds = 120)
    assertEquals(PacingTone.UNKNOWN, unknown.tone)
  }

  @Test
  fun pacingSummaryAggregatesMeasuredEntriesOnly() {
    val entries =
      listOf(
        sampleEntry("a", planned = 600, actual = 610),
        sampleEntry("b", planned = 600, actual = 660),
        sampleEntry("c", planned = 0, actual = 100),
      )
    val summary = computePacingSummary(entries, toleranceSeconds = 30)
    assertEquals(3, summary.totalMeetings)
    assertEquals(2, summary.measuredMeetings)
    assertEquals(1, summary.onTrackCount)
    assertEquals(1, summary.behindCount)
    assertEquals(0, summary.aheadCount)
    assertEquals(35, summary.averageDeltaSeconds)
    assertEquals(PacingTone.BEHIND, summary.averageTone)
  }

  @Test
  fun buildLocalHistoryEntrySkipsPlaceholdersAndNonPacingItems() {
    val json =
      JSONObject()
        .put("activeProfileId", "p1")
        .put(
          "meeting",
          JSONObject()
            .put("week", 52)
            .put("year", 2026)
            .put("dateRange", "21-27 dez")
        )
        .put(
          "operation",
          JSONObject().put(
            "timeline",
            JSONObject()
              .put("sessionId", "sess-1")
              .put("phase", "complete")
              .put("completedSeconds", 600)
              .put("actualCompletedSeconds", 585)
              .put("completedItemIds", JSONArray().put("seg-1"))
              .put("actualSecondsByItemId", JSONObject().put("seg-1", 585))
              .put(
                "schedule",
                JSONArray()
                  .put(
                    JSONObject()
                      .put("id", "ph")
                      .put("title", "Placeholder")
                      .put("kind", "placeholder")
                      .put("durationSeconds", 60)
                      .put("countsInPacing", true)
                  )
                  .put(
                    JSONObject()
                      .put("id", "no-pace")
                      .put("title", "Cântico")
                      .put("kind", "song")
                      .put("durationSeconds", 180)
                      .put("countsInPacing", false)
                  )
                  .put(
                    JSONObject()
                      .put("id", "seg-1")
                      .put("title", "Tesouros")
                      .put("kind", "part")
                      .put("durationSeconds", 600)
                      .put("countsInPacing", true)
                  )
              )
          )
        )
    val entry = buildLocalHistoryEntry(RemoteState.parse(json), todayIso = "2026-12-27")
    assertNotNull(entry)
    assertEquals("p1-sess-1", entry!!.id)
    assertEquals(1, entry.items.size)
    assertEquals("Tesouros", entry.items.first().title)
    assertEquals(585, entry.items.first().actualSeconds)
    assertTrue(entry.items.first().completed)

    val emptyState = RemoteState.parse(JSONObject())
    assertNull(buildLocalHistoryEntry(emptyState))
  }

  @Test
  fun parseMergeAndSerializeRoundTripPreferServerOnDuplicateId() {
    val serverJson =
      JSONObject().put(
        "history",
        JSONArray().put(
          JSONObject()
            .put("id", "dup-1")
            .put("profileId", "p1")
            .put("profileName", "Central")
            .put("date", "2026-12-27")
            .put("week", 52)
            .put("year", 2026)
            .put("plannedSeconds", 900)
            .put("actualSeconds", 910)
            .put("completedCount", 2)
            .put("totalCount", 2)
            .put("items", JSONArray())
        )
      )
    val serverEntries = parseHistoryResponseJson(serverJson, HistorySource.SERVER)
    val localEntries = listOf(sampleEntry("dup-1", 600, 500), sampleEntry("loc-2", 600, 590))
    val merged = mergeHistoryEntries(serverEntries, localEntries)
    assertEquals(2, merged.size)
    val dup = merged.first { it.id == "dup-1" }
    assertEquals(HistorySource.SERVER, dup.source)
    assertEquals(900, dup.plannedSeconds)

    val restored = parseLocalHistory(serializeLocalHistory(localEntries))
    assertEquals(2, restored.size)
    assertEquals("dup-1", restored.first().id)
    assertEquals(HistorySource.LOCAL, restored.first().source)
  }

  @Test
  fun formattingHelpersProduceCompactReadableStrings() {
    assertEquals("1h 5m", formatCompactDuration(3900))
    assertEquals("10m", formatCompactDuration(600))
    assertEquals("+2m", formatSignedDelta(120))
    assertEquals("−1m 30s", formatSignedDelta(-90))
    assertEquals("±0s", formatSignedDelta(0))
  }

  @Test
  fun historySheetShowsEmptyState() {
    val store = LocalMeetingHistoryStore(rule.activity)
    store.clear()

    rule.setContent {
      MeetingPanelTheme {
        MeetingHistorySheet(
          s = RemoteState.parse(JSONObject().put("activeProfileId", "p1")),
          host = "",
          onDismiss = {},
          canOperate = true,
        )
      }
    }
    rule.onNodeWithTag("history_empty_state").assertIsDisplayed()
  }

  @Test
  fun historySheetShowsCachedSummary() {
    val store = LocalMeetingHistoryStore(rule.activity)
    store.clear()
    store.upsert(sampleEntry("local-summary-1", planned = 600, actual = 615))

    rule.setContent {
      MeetingPanelTheme {
        MeetingHistorySheet(
          s = RemoteState.parse(JSONObject().put("activeProfileId", "p1")),
          host = "127.0.0.1",
          onDismiss = {},
          canOperate = true,
        )
      }
    }
    rule.waitUntil(5_000) {
      rule.onAllNodesWithTag("history_search_input").fetchSemanticsNodes().isNotEmpty()
    }
    rule.onNodeWithTag("history_search_input").assertIsDisplayed()
    rule.onNodeWithTag("history_filter_all").assertIsDisplayed()
    rule.onNodeWithTag("history_summary_card").assertIsDisplayed()
    rule.onNodeWithTag("history_trend_chart").performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag("history_copy_button").performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag("history_share_button").performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag("history_pdf_button").performScrollTo().assertIsDisplayed()
    rule.onNodeWithText("21-27 dez").performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag("history_copy_button").performScrollTo().performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("history_feedback_banner").performScrollTo().assertIsDisplayed()
    store.clear()
  }

  @Test
  fun historySheetShowsFilterEmptyStateWhenSearchHasNoMatch() {
    val store = LocalMeetingHistoryStore(rule.activity)
    store.clear()
    store.upsert(sampleEntry("filter-1", planned = 600, actual = 615))

    rule.setContent {
      MeetingPanelTheme {
        MeetingHistorySheet(
          s = RemoteState.parse(JSONObject().put("activeProfileId", "p1")),
          host = "127.0.0.1",
          onDismiss = {},
          canOperate = true,
        )
      }
    }
    rule.onNodeWithTag("history_search_input").performTextInput("semana_inexistente_xyz")
    rule.waitForIdle()
    rule.onNodeWithTag("history_filter_empty_state").assertIsDisplayed()
    store.clear()
  }

  @Test
  fun filterHistoryEntriesMatchesStatusProfileAndAccentInsensitiveQuery() {
    val entries =
      listOf(
        sampleEntry("e1", planned = 600, actual = 520, week = 50),
        sampleEntry("e2", planned = 600, actual = 610, week = 51),
        sampleEntry("e3", planned = 600, actual = 720, week = 52)
          .copy(
            profileId = "p2",
            profileName = "Congregação Norte",
            items = listOf(MeetingHistoryItem("Joias espirituais", 600, 720, completed = true)),
          ),
      )

    val behind = filterHistoryEntries(entries, "all", HistoryStatusFilter.BEHIND, "", 30)
    assertEquals(listOf("e3"), behind.map { it.id })

    val byQuery = filterHistoryEntries(entries, "all", HistoryStatusFilter.ALL, "joias congregacao", 30)
    assertEquals(listOf("e3"), byQuery.map { it.id })

    val byProfile = filterHistoryEntries(entries, "p1", HistoryStatusFilter.ALL, "", 30)
    assertEquals(listOf("e1", "e2"), byProfile.map { it.id })

    val byWeek = filterHistoryEntries(entries, "all", HistoryStatusFilter.ALL, "S51", 30)
    assertEquals(listOf("e2"), byWeek.map { it.id })
  }

  @Test
  fun computeTopBehindPartsAggregatesAndOrdersByTotalExcess() {
    val entries =
      listOf(
        sampleEntry("a", planned = 600, actual = 720).copy(
          items =
            listOf(
              MeetingHistoryItem("Estudo Bíblico", 1800, 1980, completed = true),
              MeetingHistoryItem("Tesouros", 600, 660, completed = true),
            )
        ),
        sampleEntry("b", planned = 600, actual = 720).copy(
          items =
            listOf(
              MeetingHistoryItem("Estudo biblico", 1800, 1920, completed = true),
              MeetingHistoryItem("Comentários", 180, 170, completed = true),
            )
        ),
      )
    val insights = computeTopBehindParts(entries, toleranceSeconds = 30, limit = 4)
    assertEquals(2, insights.size)
    assertEquals("Estudo Bíblico", insights[0].title)
    assertEquals(2, insights[0].occurrences)
    assertEquals(300, insights[0].totalOverSeconds)
    assertEquals(150, insights[0].avgOverSeconds)
    assertEquals("Tesouros", insights[1].title)
  }

  @Test
  fun historyPdfPaginationAndAtomicCacheWriteWork() {
    assertEquals(1, estimateHistoryPdfPages(entryCount = 2, topBehindCount = 0))
    assertEquals(1, estimateHistoryPdfPages(entryCount = 10, topBehindCount = 3))
    assertTrue(estimateHistoryPdfPages(entryCount = 40, topBehindCount = 4) >= 2)

    val dir = java.io.File(rule.activity.cacheDir, "reports_test_history")
    dir.deleteRecursively()
    val saved =
      writeReportPdfToCache(
        dir = dir,
        fileName = "historico-ritmo.pdf",
        bytes = "%PDF-1.4\n%%EOF".toByteArray(Charsets.US_ASCII),
      )
    assertTrue(saved.exists())
    assertTrue(saved.name.endsWith(".pdf"))
    assertEquals("%PDF", String(saved.readBytes().copyOfRange(0, 4), Charsets.US_ASCII))
    dir.deleteRecursively()
  }

  @Test
  fun buildPacingTrendPointsOrdersChronologicallyAndNormalizes() {
    assertTrue(buildPacingTrendPoints(emptyList()).isEmpty())
    val entries =
      listOf(
        sampleEntry("newest", planned = 600, actual = 720, week = 52),
        sampleEntry("unknown", planned = 0, actual = 120, week = 51),
        sampleEntry("middle", planned = 600, actual = 610, week = 50),
        sampleEntry("oldest", planned = 600, actual = 510, week = 49),
      )
    val points = buildPacingTrendPoints(entries, toleranceSeconds = 30, weekPrefix = "S", maxPoints = 2)
    assertEquals(2, points.size)
    assertEquals("middle", points[0].id)
    assertEquals("S50", points[0].label)
    assertEquals(PacingTone.ON_TRACK, points[0].tone)
    assertEquals("newest", points[1].id)
    assertEquals("S52", points[1].label)
    assertEquals(PacingTone.BEHIND, points[1].tone)
    assertTrue(points.all { it.normalizedRatio in -1f..1f })
    assertEquals(1f, points[1].normalizedRatio, 0.001f)
  }

  @Test
  fun buildHistorySummaryTextFormatsPlainTextWithoutSecrets() {
    val labels =
      HistoryExportLabels(
        title = "Histórico e ritmo",
        congregationPrefix = "Congregação",
        averageLabel = "Ritmo médio",
        meetingsCount = { n -> "$n reuniões" },
        aheadLabel = "Adiantado",
        onTrackLabel = "No ritmo",
        behindLabel = "Atrasado",
        unknownLabel = "Indeterminado",
        weekPrefix = "S",
        recentHeader = "Reuniões recentes",
      )
    assertEquals(
      "",
      buildHistorySummaryText(
        entries = emptyList(),
        summary = computePacingSummary(emptyList()),
        congregationLabel = "Central",
        toleranceSeconds = 30,
        labels = labels,
      ),
    )
    val entries =
      listOf(
        sampleEntry("e1", planned = 600, actual = 615, week = 52),
        sampleEntry("e2", planned = 600, actual = 700, week = 51),
      )
    val summary = computePacingSummary(entries, toleranceSeconds = 30)
    val text =
      buildHistorySummaryText(
        entries = entries,
        summary = summary,
        congregationLabel = "Central",
        toleranceSeconds = 30,
        labels = labels,
      )
    assertTrue(text.contains("Histórico e ritmo"))
    assertTrue(text.contains("Congregação: Central"))
    assertTrue(text.contains("2 reuniões"))
    assertTrue(text.contains("Reuniões recentes"))
    assertTrue(text.contains("• 21-27 dez"))
    assertTrue(!text.contains("token", ignoreCase = true))
    assertTrue(!text.contains("192.168."))
    assertTrue(!text.contains("127.0.0.1"))
  }

  @Test
  fun csvExportEscapesCommasQuotesAndNeutralizesFormulas() {
    assertEquals("'=SUM(A1)", escapeCsvCell("=SUM(A1)"))
    assertTrue(escapeCsvCell("=CMD|' /C calc'!A0").startsWith("'="))
    assertTrue(escapeCsvCell("+1234").startsWith("'+"))
    assertTrue(escapeCsvCell("@evil").startsWith("'@"))
    assertEquals("\"a, \"\"b\"\"\"", escapeCsvCell("a, \"b\""))

    val labels =
      HistoryCsvLabels(
        colDate = "Data",
        colWeek = "Semana",
        colProfile = "Congregação",
        colMeeting = "Reunião",
        colPlannedSec = "Planejado (s)",
        colActualSec = "Realizado (s)",
        colDeltaSec = "Desvio (s)",
        colCompleted = "Concluídas",
        colTotal = "Total",
        colSource = "Origem",
        sourceServer = "PC",
        sourceLocal = "Local",
      )
    val csv = buildHistoryCsv(listOf(sampleEntry("csv-1", planned = 600, actual = 630, week = 52)), labels)
    assertTrue(csv.startsWith("\uFEFFData,Semana,Congregação"))
    assertTrue(csv.contains("2026-12-27,2026-W52,Central,21-27 dez,600,630,30,1,1,Local"))
    // Delta negativo é número na planilha, nunca texto "'-30".
    val aheadCsv = buildHistoryCsv(listOf(sampleEntry("csv-2", planned = 600, actual = 570, week = 52)), labels)
    assertTrue(aheadCsv.contains(",600,570,-30,"))
    assertFalse(aheadCsv.contains("'-30"))
    assertTrue(!csv.contains("token", ignoreCase = true))
    assertTrue(!csv.contains("192.168."))
  }

  @Test
  fun historySheetInteractiveChartCsvAndConfirmedUndoDelete() {
    val store = LocalMeetingHistoryStore(rule.activity)
    store.clear()
    store.upsert(sampleEntry("undo-1", planned = 600, actual = 660))

    rule.setContent {
      MeetingPanelTheme {
        MeetingHistorySheet(
          s = RemoteState.parse(JSONObject().put("activeProfileId", "p1")),
          host = "127.0.0.1",
          onDismiss = {},
          canOperate = true,
        )
      }
    }
    rule.onNodeWithTag("history_csv_button").performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag("history_trend_bar_0").performScrollTo().performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("history_trend_detail").performScrollTo().assertIsDisplayed()

    rule.onNodeWithTag("history_entry_undo-1").performScrollTo().performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("history_delete_local_undo-1").performScrollTo().performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("history_confirm_delete_entry").performClick()
    rule.waitUntil(5_000) { store.load().isEmpty() }
    assertTrue(store.load().isEmpty())

    rule.onNodeWithTag("history_undo_delete_button").performScrollTo().performClick()
    rule.waitUntil(5_000) { store.load().size == 1 }
    assertEquals(1, store.load().size)
    store.clear()
  }

  @Test
  fun deletedLocalCopyDoesNotResurrectAndUndoRestores() {
    val store = LocalMeetingHistoryStore(rule.activity)
    store.clear()
    val entry = sampleEntry("tomb-1", planned = 600, actual = 615)
    assertTrue(store.upsertObserved(entry))
    store.delete(entry.id)
    assertTrue(store.load().isEmpty())
    assertFalse(store.upsertObserved(entry))
    assertTrue(store.load().isEmpty())
    store.upsert(entry) // desfazer manual limpa a lápide
    assertEquals(1, store.load().size)
    store.clear()
    assertFalse(store.upsertObserved(entry))
    store.clear()
  }

  @Test
  fun previewObserverNeverWritesHistory() {
    val store = LocalMeetingHistoryStore(rule.activity)
    store.clear()
    val json =
      JSONObject()
        .put("activeProfileId", "p1")
        .put(
          "operation",
          JSONObject().put(
            "timeline",
            JSONObject()
              .put("sessionId", "preview-1")
              .put("phase", "complete")
              .put("completedSeconds", 600)
              .put("actualCompletedSeconds", 615)
              .put("completedItemIds", JSONArray().put("seg-1"))
              .put("actualSecondsByItemId", JSONObject().put("seg-1", 615))
              .put(
                "schedule",
                JSONArray().put(
                  JSONObject()
                    .put("id", "seg-1")
                    .put("title", "Parte")
                    .put("kind", "part")
                    .put("durationSeconds", 600)
                    .put("countsInPacing", true)
                )
              )
          )
        )
    rule.setContent {
      MeetingPanelTheme {
        LocalMeetingHistoryObserver(state = RemoteState.parse(json), isPreview = true)
      }
    }
    rule.waitForIdle()
    assertTrue(store.load().isEmpty())
  }

  @Test
  fun historyExportWriterPreservesCsvExtension() {
    val dir = java.io.File(rule.activity.cacheDir, "reports_test_history_csv")
    dir.deleteRecursively()
    val saved = writeHistoryExportToCache(dir, "historico-ritmo.csv", "a,b".toByteArray())
    assertTrue(saved.exists())
    assertTrue(saved.name.endsWith(".csv"))
    dir.deleteRecursively()
  }

  @Test
  fun panelMotionApprovedDurationsRemainUnchanged() {
    assertEquals(150, PanelMotion.QUICK_MS)
    assertEquals(240, PanelMotion.STANDARD_MS)
    assertEquals(300, PanelMotion.EXIT_MS)
    assertEquals(460, PanelMotion.SCENE_MS)
    assertEquals(180, PanelMotion.DIALOG_EXIT_MS)
  }

  private fun sampleEntry(
    id: String,
    planned: Int,
    actual: Int,
    week: Int = 52,
  ): MeetingHistoryEntry =
    MeetingHistoryEntry(
      id = id,
      profileId = "p1",
      profileName = "Central",
      date = "2026-12-27",
      dateRange = "21-27 dez",
      week = week,
      year = 2026,
      plannedSeconds = planned,
      actualSeconds = actual,
      completedCount = 1,
      totalCount = 1,
      items = listOf(MeetingHistoryItem("Tesouros", planned, actual, completed = true)),
      source = HistorySource.LOCAL,
      host = "127.0.0.1",
    )
}
