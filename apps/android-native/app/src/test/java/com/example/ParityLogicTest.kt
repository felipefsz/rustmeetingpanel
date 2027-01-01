package com.example

import com.example.core.PacingKind
import com.example.core.RemoteState
import com.example.core.GuidedTimerStart
import com.example.core.customTimerSeconds
import com.example.core.guidedTimerStart
import com.example.core.nextCueTarget
import com.example.core.timelinePreselectedId
import com.example.core.lowerBatchSetBody
import com.example.core.lowerLayoutBody
import com.example.core.lowerPositionsBody
import com.example.core.meetingTimeToday
import com.example.core.overlaySnapshot
import com.example.core.pacingInfo
import com.example.core.pendingAutomation
import com.example.core.scheduledCountdownSeconds
import com.example.core.speakerSlotIndices
import com.example.core.timerOvertimeSeconds
import com.example.core.undoSteps
import com.example.ui.remote.buildPreviewRemoteState
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Bloco 7: ritmo, lote/layout LT, programado/custom/overtime, undo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ParityLogicTest {

  private fun state(timeline: String, settings: String = "{}", overlay: String = "{}") =
    RemoteState.parse(
      """{"operation":{"timeline":$timeline},"settings":$settings,"overlay":$overlay,
         "meeting":{"program":[{"id":"part-2","title":"2. Conversa"}]}}"""
    )

  private val schedule =
    """[{"id":"part-1","kind":"part","durationSeconds":600,"durationKnown":true},
        {"id":"part-2","kind":"part","durationSeconds":180,"durationKnown":true},
        {"id":"closing-comments","kind":"closing","durationSeconds":180,"durationKnown":true}]"""

  @Test
  fun pacingStates() {
    // Sem sessão = não iniciada; desativada/automático off têm selo próprio.
    assertEquals(
      PacingKind.NOT_STARTED,
      pacingInfo(state("""{"phase":"idle","schedule":$schedule}"""))?.kind,
    )
    assertEquals(
      "Desativada",
      pacingInfo(
        state("""{"phase":"running","sessionId":"s","schedule":$schedule}""",
          """{"timelineEnabled":false}"""))?.text,
    )
    // No ritmo: 100s de segmento dentro dos 600 planejados.
    val onTime = state(
      """{"phase":"running","sessionId":"s","activeItemId":"part-1",
          "segmentElapsedSeconds":100,"completedSeconds":0,"actualCompletedSeconds":0,
          "schedule":$schedule}""")
    assertEquals("No ritmo", pacingInfo(onTime)?.text)
    // Atrasada: segmento estourou 200s além do planejado (> warning 120).
    val late = state(
      """{"phase":"running","sessionId":"s","activeItemId":"part-1",
          "segmentElapsedSeconds":800,"completedSeconds":0,"actualCompletedSeconds":0,
          "schedule":$schedule}""")
    assertEquals(PacingKind.CRITICAL, pacingInfo(late)?.kind)
    assertEquals("Atrasada +3:20", pacingInfo(late)?.text)
    // Estudo (antes dos finais) absorve excesso até 180s dos finais.
    val study = state(
      """{"phase":"running","sessionId":"s","activeItemId":"part-2",
          "segmentElapsedSeconds":280,"completedSeconds":600,"actualCompletedSeconds":600,
          "schedule":$schedule}""")
    assertEquals("No ritmo", pacingInfo(study)?.text)
    // Desconhecido = indeterminado (política exclude).
    val unknown = state(
      """{"phase":"running","sessionId":"s","activeItemId":"part-1",
          "segmentElapsedSeconds":100,"unknownSegmentCount":1,"schedule":$schedule}""")
    assertEquals("Ritmo indeterminado", pacingInfo(unknown)?.text)
    assertNull(pacingInfo(RemoteState.parse("{}")))
  }

  @Test
  fun pendingAutomationLabel() {
    assertEquals(
      "cover",
      pendingAutomation(state("""{"phase":"running","pendingCoverAt":"x","schedule":[]}"""))?.kind,
    )
    assertEquals(
      "A seguir automático: preparar 2. Conversa",
      pendingAutomation(state("""{"phase":"running","pendingPartId":"part-2","schedule":[]}"""))?.label,
    )
    assertNull(pendingAutomation(state("""{"phase":"idle","schedule":[]}""")))
  }

  @Test
  fun lowerBatchAndLayout() {
    val s = state(
      """{"phase":"idle","schedule":[]}""",
      """{"speakerSlotCount":2}""",
      """{"speakers":[{"name":"Ana"},{"name":""},{"name":"Caio","description":"x"}],
          "activeSpeakerIndices":[0]}""",
    )
    // Slot nomeado além do configurado aparece (2 -> 3), igual speakerSlots().
    assertEquals(listOf(0, 1, 2), speakerSlotIndices(s))
    // Lote filtra vazia (1) e exibe conjunto.
    val body = lowerBatchSetBody(s, setOf(0, 1, 2))!!
    assertEquals("[0,2]", body.optJSONArray("indices")?.toString())
    // Mesmo conjunto no ar = ocultar (toggle).
    val onAir = state(
      """{"phase":"idle","schedule":[]}""", """{"speakerSlotCount":4}""",
      """{"speakers":[{"name":"Ana"},{"name":"Bia"}],"activeSpeakerIndices":[0,1]}""")
    assertEquals("[]", lowerBatchSetBody(onAir, setOf(0, 1))!!.optJSONArray("indices")?.toString())
    // Sem nome = null (UI avisa e abre editor).
    val empty = state("""{"phase":"idle","schedule":[]}""", "{}", """{"speakers":[{}]}""")
    assertNull(lowerBatchSetBody(empty, emptySet()))
    // Layout normaliza valores fora do contrato.
    val layout = lowerLayoutBody(3, "x", "y")
    assertEquals(2, layout.optInt("speakerSlotCount"))
    assertEquals("split", layout.optString("lowerThirdLayout"))
    assertEquals("shrink", layout.optString("lowerThirdLongName"))
    assertEquals(
      """["left","center","center","center"]""",
      lowerPositionsBody(listOf("left", "up")).optJSONArray("speakerPositions")?.toString(),
    )
  }

  @Test
  fun timerCustomOvertimeScheduled() {
    assertEquals(420, customTimerSeconds("7"))
    assertNull(customTimerSeconds("0"))
    assertNull(customTimerSeconds("181"))
    assertNull(customTimerSeconds("abc"))
    val over = RemoteState.parse(
      """{"timer":{"displayMode":"timer","status":"running","durationSeconds":300,
                   "elapsedSeconds":330,"remainingSeconds":0}}""")
    assertEquals(30, timerOvertimeSeconds(over.timer))
    assertEquals(45, timerOvertimeSeconds(over.timer, 15))
    val stopwatch = RemoteState.parse(
      """{"timer":{"displayMode":"stopwatch","status":"running","durationSeconds":300,
                   "elapsedSeconds":330}}""")
    assertEquals(0, timerOvertimeSeconds(stopwatch.timer))
    // Horário: hub (quarta=3) × manual; fora do dia = null.
    val cal = JSONObject(
      """{"meetingTimes":{"midweekDay":3,"midweekTime":"19:30:00",
                          "weekendDay":0,"weekendTime":"09:30"}}""")
    val hub = state("""{"phase":"idle","schedule":[]}""").settings
    assertEquals("19:30", meetingTimeToday(hub, cal, 3))
    assertEquals("09:30", meetingTimeToday(hub, cal, 0))
    assertNull(meetingTimeToday(hub, cal, 1))
    val manual = state(
      """{"phase":"idle","schedule":[]}""",
      """{"meetingTimeSource":"manual","meetingTimeManual":"18:45"}""").settings
    assertEquals("18:45", meetingTimeToday(manual, cal, 3))
    assertNull(meetingTimeToday(manual, cal, 2))
    assertEquals(300, scheduledCountdownSeconds(0, 300_000))
    assertNull(scheduledCountdownSeconds(300_000, 300_000))
  }

  @Test
  fun undoStepsMirrorWeb() {
    val prev = overlaySnapshot(
      state("""{"phase":"idle","schedule":[]}""", "{}",
        """{"visible":true,"mode":"cover","selectedPartId":"part-2"}"""))
    val cur = overlaySnapshot(
      state("""{"phase":"idle","schedule":[]}""", "{}",
        """{"visible":true,"mode":"timer","selectedPartId":"part-2"}"""))
    val steps = undoSteps(prev, cur)
    assertEquals(1, steps.size)
    assertEquals("cover", steps[0].body.optString("action"))
    // Lower anterior: hide + set absoluto único; seleção volta junto.
    val prevLt = overlaySnapshot(
      state("""{"phase":"idle","schedule":[]}""", "{}",
        """{"visible":false,"mode":"","selectedPartId":"part-1","activeSpeakerIndices":[0,2]}"""))
    val stepsLt = undoSteps(prevLt, cur)
    assertEquals(
      listOf("hide", "set", "select"),
      stepsLt.map { it.body.optString("action") },
    )
    assertEquals("[0,2]", stepsLt[1].body.optJSONArray("indices")?.toString())
    assertTrue(undoSteps(cur, cur).isEmpty())
  }

  @Test
  fun timerModeCapabilitiesMatchClockStopwatchAndTimer() {
    val clock = com.example.core.timerModeCapabilities("clock")
    assertTrue(clock.isClock)
    assertEquals(false, clock.showTransport)
    assertEquals(false, clock.showPresetsAndManual)
    assertEquals(false, clock.showAutoCoverToggle)
    assertEquals(false, clock.showProgress)

    val stopwatch = com.example.core.timerModeCapabilities("stopwatch")
    assertTrue(stopwatch.isStopwatch)
    assertTrue(stopwatch.showTransport)
    assertTrue(stopwatch.showPresetsAndManual)
    assertEquals(false, stopwatch.showAutoCoverToggle)

    val timer = com.example.core.timerModeCapabilities("timer")
    assertTrue(timer.showTransport)
    assertTrue(timer.showPresetsAndManual)
    assertTrue(timer.showScheduleButton)
    assertTrue(timer.showAutoCoverToggle)
    assertTrue(timer.showProgress)
  }

  @Test
  fun previewSequenceIsMeetingOrder() {
    val ids = buildPreviewRemoteState(false).timeline.schedule.map { it.id }
    assertEquals("pre-meeting-timer", ids.first())
    assertTrue(ids.indexOf("seg-p7") < ids.indexOf("closing-comments"))
    assertTrue(ids.indexOf("closing-comments") < ids.indexOf("seg-end-song"))
    assertEquals("seg-end-song", ids.last())
  }

  @Test
  fun bloco13NextCuePreselectAndGuidedTimer() {
    fun cueState(selected: String) = RemoteState.parse(
      """{"overlay":{"selectedPartId":"$selected"},
          "meeting":{"program":[{"id":"p1","title":"1"},{"id":"p2","title":"2"}]}}"""
    )
    assertEquals("p1", nextCueTarget(cueState(""))?.id) // sem seleção: primeira
    assertEquals("p2", nextCueTarget(cueState("p1"))?.id)
    assertNull(nextCueTarget(cueState("p2"))) // última: desabilitado
    assertNull(nextCueTarget(RemoteState.parse("{}")))

    val sched = """[{"id":"p1","kind":"part","partId":"p1"},
                    {"id":"p2","kind":"part","partId":"p2"},
                    {"id":"closing-comments","kind":"closing","partId":""}]"""
    fun tlState(tl: String, selected: String = "") = RemoteState.parse(
      """{"operation":{"timeline":$tl},"overlay":{"selectedPartId":"$selected"}}"""
    )
    // Toque do operador vence o esperado; nunca o ativo (um só tracejado).
    val running = tlState(
      """{"phase":"running","activeItemId":"p1","expectedItemId":"p2","schedule":$sched}""")
    assertEquals("p2", timelinePreselectedId(running))
    assertEquals("closing-comments", timelinePreselectedId(running, "closing-comments"))
    assertEquals("p2", timelinePreselectedId(running, "p1"))
    // Sem ativo: parte selecionada é a pré-selecionada.
    val idle = tlState("""{"phase":"idle","schedule":$sched}""", selected = "p2")
    assertEquals("p2", timelinePreselectedId(idle))

    // Guiado: relógio só mostra; futuro pergunta; passado/sem horário agora.
    assertEquals(GuidedTimerStart.SHOW_ONLY, guidedTimerStart("clock", 2000, 1000))
    assertEquals(GuidedTimerStart.ASK_SCHEDULE, guidedTimerStart("timer", 2000, 1000))
    assertEquals(GuidedTimerStart.START_NOW, guidedTimerStart("timer", 500, 1000))
    assertEquals(GuidedTimerStart.START_NOW, guidedTimerStart("timer", 0, 1000))
    assertEquals(
      GuidedTimerStart.ASK_SCHEDULE,
      guidedTimerStart("timer", 0, 1000, alreadyScheduled = true),
    )
  }
}
