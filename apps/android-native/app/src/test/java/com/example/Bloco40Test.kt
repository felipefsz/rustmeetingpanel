package com.example

import android.content.Context
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.example.core.RemoteState
import com.example.system.SalaoWidgetProvider
import com.example.ui.remote.VolumeCueDirection
import com.example.ui.remote.previousCueTarget
import com.example.ui.remote.resolveVolumeCueAction
import com.example.ui.remote.volumeCueConfirmEnabled
import com.example.ui.remote.volumeModalOpen
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Bloco 40: widget sem IP/broadcast contido + volume com confirmação. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Bloco40Test {

  private val context: Context = ApplicationProvider.getApplicationContext()

  private fun sampleState(selectedPartId: String, behavior: String = "preview"): RemoteState {
    val json =
      JSONObject()
        .put("settings", JSONObject().put("nextCueBehavior", behavior))
        .put("overlay", JSONObject().put("selectedPartId", selectedPartId))
        .put(
          "meeting",
          JSONObject()
            .put(
              "program",
              JSONArray()
                .put(JSONObject().put("id", "p1").put("title", "Parte 1"))
                .put(JSONObject().put("id", "p2").put("title", "Parte 2"))
                .put(JSONObject().put("id", "p3").put("title", "Parte 3")),
            ),
        )
    return RemoteState.parse(json.toString())
  }

  @Test
  fun widgetNeverShowsIpInTitleOrStatus() {
    val views =
      SalaoWidgetProvider.buildRemoteViews(
        context = context,
        alias = "",
        hasPc = true,
        hostForLaunch = "192.168.0.15",
        reachable = true,
        lastCheckedHhMm = "19:45",
        expanded = true,
      )
    val root = views.apply(context, null)
    val title = root.findViewById<TextView>(R.id.widget_title).text.toString()
    val status = root.findViewById<TextView>(R.id.widget_status).text.toString()
    assertEquals(context.getString(R.string.widget_pc_title), title)
    assertFalse(status.contains("192.168"))
    assertTrue(status.contains("19:45"))
    assertEquals(View.VISIBLE, root.findViewById<View>(R.id.widget_quick_actions).visibility)
  }

  @Test
  fun widgetAliasThatIsIpBecomesGeneric() {
    assertEquals("", SalaoWidgetProvider.widgetDisplayAlias("192.168.0.15", "192.168.0.15"))
    assertEquals("", SalaoWidgetProvider.widgetDisplayAlias("10.0.0.7", "192.168.0.15"))
    assertEquals("Salão Central", SalaoWidgetProvider.widgetDisplayAlias(" Salão Central ", "192.168.0.15"))
    assertEquals("", SalaoWidgetProvider.widgetDisplayAlias("Salão 192.168.0.15", "192.168.0.15"))
    assertEquals("", SalaoWidgetProvider.widgetDisplayAlias("fe80::1", "192.168.0.15"))
    val views =
      SalaoWidgetProvider.buildRemoteViews(
        context = context,
        alias = "Salão Central",
        hasPc = true,
        hostForLaunch = "192.168.0.15",
        reachable = false,
      )
    val root = views.apply(context, null)
    assertEquals(
      "Salão Central",
      root.findViewById<TextView>(R.id.widget_title).text.toString(),
    )
    assertFalse(
      root.findViewById<TextView>(R.id.widget_status).text.toString().contains("192.168")
    )
  }

  @Test
  fun widgetNoPcIsConnectCtaAndHidesQuickActions() {
    val views =
      SalaoWidgetProvider.buildRemoteViews(
        context = context,
        alias = "",
        hasPc = false,
        hostForLaunch = null,
        reachable = false,
        expanded = true,
      )
    val root = views.apply(context, null)
    assertEquals(
      context.getString(R.string.widget_connect_title),
      root.findViewById<TextView>(R.id.widget_title).text.toString(),
    )
    assertEquals(View.GONE, root.findViewById<View>(R.id.widget_quick_actions).visibility)
  }

  @Test
  fun widgetExpandedThresholdAvoidsClippingBand() {
    // Conteúdo expandido mede 128dp: 110–131 não expande (cortava).
    assertFalse(SalaoWidgetProvider.widgetExpanded(110))
    assertFalse(SalaoWidgetProvider.widgetExpanded(120))
    assertFalse(SalaoWidgetProvider.widgetExpanded(131))
    assertTrue(SalaoWidgetProvider.widgetExpanded(132))
    assertTrue(SalaoWidgetProvider.widgetExpanded(160))
    // Fonte 1.5x: limiar sobe junto, expandido não nasce cortado.
    assertFalse(SalaoWidgetProvider.widgetExpanded(160, fontScale = 1.5f))
    assertTrue(SalaoWidgetProvider.widgetExpanded(198, fontScale = 1.5f))
  }

  @Test
  fun widgetMeetingLabelHidesWhenNarrow() {
    assertFalse(SalaoWidgetProvider.widgetShowMeetingLabel(250))
    assertTrue(SalaoWidgetProvider.widgetShowMeetingLabel(300))
    assertTrue(SalaoWidgetProvider.widgetShowMeetingLabel(0))
  }

  @Test
  fun widgetProbeThrottleAndCoalesce() {
    assertTrue(SalaoWidgetProvider.widgetShouldProbe(nowMs = 100_000, lastProbeMs = 0, inFlight = false))
    assertFalse(
      SalaoWidgetProvider.widgetShouldProbe(nowMs = 100_000, lastProbeMs = 90_000, inFlight = false)
    )
    assertTrue(
      SalaoWidgetProvider.widgetShouldProbe(nowMs = 130_000, lastProbeMs = 100_000, inFlight = false)
    )
    assertFalse(
      SalaoWidgetProvider.widgetShouldProbe(nowMs = 999_000, lastProbeMs = 0, inFlight = true)
    )
  }

  @Test
  fun volumePreviousBoundsReturnNullSoSystemVolumeWorks() {
    assertNull(previousCueTarget(sampleState("")))
    assertNull(previousCueTarget(sampleState("p1")))
    assertEquals("p1", previousCueTarget(sampleState("p2"))?.id)
    assertNull(resolveVolumeCueAction(sampleState("p3"), VolumeCueDirection.NEXT))
    assertNull(resolveVolumeCueAction(sampleState("p1"), VolumeCueDirection.PREVIOUS))
  }

  @Test
  fun volumePreviewPreparesAndAirRequiresFrozenConfirm() {
    val previewNext = resolveVolumeCueAction(sampleState("p1", "preview"), VolumeCueDirection.NEXT)!!
    assertFalse(previewNext.isAirMode)
    assertEquals("nextCue", previewNext.payload.optString("action"))
    assertEquals("p2", previewNext.targetId)

    val previewPrev =
      resolveVolumeCueAction(sampleState("p2", "preview"), VolumeCueDirection.PREVIOUS)!!
    assertEquals("select", previewPrev.payload.optString("action"))
    assertEquals("p1", previewPrev.payload.optString("partId"))

    val airNext = resolveVolumeCueAction(sampleState("p1", "air"), VolumeCueDirection.NEXT)!!
    assertTrue(airNext.isAirMode)
    assertTrue(volumeCueConfirmEnabled(airNext, sampleState("p1", "air")))
    // Alvo mudou com o diálogo aberto: confirmar desabilita.
    assertFalse(volumeCueConfirmEnabled(airNext, sampleState("p2", "air")))
    // Comportamento voltou p/ prévia: não põe no ar.
    assertFalse(volumeCueConfirmEnabled(airNext, sampleState("p1", "preview")))
    assertFalse(volumeCueConfirmEnabled(airNext, null))

    val airPrev = resolveVolumeCueAction(sampleState("p3", "air"), VolumeCueDirection.PREVIOUS)!!
    assertEquals("part", airPrev.payload.optString("action"))
    assertTrue(volumeCueConfirmEnabled(airPrev, sampleState("p3", "air")))
    assertFalse(volumeCueConfirmEnabled(airPrev, sampleState("p2", "air")))
  }

  @Test
  fun volumeModalOpenCoversEverySurface() {
    fun modal(
      sheetOpenCount: Int = 0,
      week: Boolean = false,
      song: Boolean = false,
      settings: Boolean = false,
      lower: Boolean = false,
      qrManager: Boolean = false,
      search: Boolean = false,
      speakerTimer: Boolean = false,
      history: Boolean = false,
      report: Boolean = false,
      pendingLiveSearch: Boolean = false,
      pendingVolumeConfirm: Boolean = false,
      confirmHideLiveMedia: Boolean = false,
    ) =
      volumeModalOpen(
        sheetOpenCount,
        week,
        song,
        settings,
        lower,
        qrManager,
        search,
        speakerTimer,
        history,
        report,
        pendingLiveSearch,
        pendingVolumeConfirm,
        confirmHideLiveMedia,
      )
    assertFalse(modal())
    assertTrue(modal(sheetOpenCount = 1)) // qualquer folha sheetCap
    assertTrue(modal(week = true))
    assertTrue(modal(song = true))
    assertTrue(modal(settings = true))
    assertTrue(modal(lower = true))
    assertTrue(modal(qrManager = true))
    assertTrue(modal(search = true))
    assertTrue(modal(speakerTimer = true))
    assertTrue(modal(history = true))
    assertTrue(modal(report = true))
    assertTrue(modal(pendingLiveSearch = true))
    assertTrue(modal(pendingVolumeConfirm = true))
    assertTrue(modal(confirmHideLiveMedia = true))
  }
}
