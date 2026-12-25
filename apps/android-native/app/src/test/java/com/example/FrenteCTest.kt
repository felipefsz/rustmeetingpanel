package com.example

import com.example.core.RemoteState
import com.example.core.buildChecklistText
import com.example.core.buildFullReportText
import com.example.core.buildMeetingReportText
import com.example.core.closingCommentsUnlocked
import com.example.core.meetingReportFileName
import com.example.ui.remote.guidedStep
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Frente C: finais só com estudo running/concluído (gate igual
 * servidor/painel/remote) + relatório da reunião em paridade com o PC
 * (mesmos números de tests/report-checklist.cjs).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FrenteCTest {

  private fun state(timeline: String, meeting: String = "{}") =
    RemoteState.parse(
      """{"operation":{"timeline":$timeline},"meeting":$meeting}"""
    )

  private val gateSchedule =
    """[{"id":"p1","kind":"part","durationSeconds":600,"durationKnown":true},
        {"id":"study","kind":"part","durationSeconds":1800,"durationKnown":true},
        {"id":"closing-comments","kind":"closing","durationSeconds":180,"durationKnown":true},
        {"id":"final-song","kind":"song","durationSeconds":190,"durationKnown":true}]"""

  private fun unlocked(timeline: String) =
    closingCommentsUnlocked(state(timeline).timeline)

  @Test
  fun closingGateOnlyStudyRunningOrCompleted() {
    // Travado: antes do estudo, estudo preparado/pausado, estudo
    // pulado (cântico final ativo/concluído, esperado=finais), finais
    // ready/paused sem estudo.
    for (timeline in listOf(
      """{"phase":"idle","schedule":$gateSchedule}""",
      """{"phase":"running","activeItemId":"p1","schedule":$gateSchedule}""",
      """{"phase":"ready","activeItemId":"study","schedule":$gateSchedule}""",
      """{"phase":"paused","activeItemId":"study","schedule":$gateSchedule}""",
      """{"phase":"media","activeItemId":"final-song","completedItemIds":["p1"],"schedule":$gateSchedule}""",
      """{"phase":"ready","activeItemId":"final-song","completedItemIds":["final-song","closing-comments"],"expectedItemId":"final-song","schedule":$gateSchedule}""",
      """{"phase":"ready","activeItemId":"closing-comments","schedule":$gateSchedule}""",
      """{"phase":"paused","activeItemId":"closing-comments","completedItemIds":["p1"],"schedule":$gateSchedule}""",
      """{"phase":"running","activeItemId":"p1","expectedItemId":"closing-comments","schedule":$gateSchedule}""",
    )) assertFalse(timeline, unlocked(timeline))
    // Liberado: estudo contando, estudo concluído, finais contando.
    for (timeline in listOf(
      """{"phase":"running","activeItemId":"study","completedItemIds":["p1"],"schedule":$gateSchedule}""",
      """{"phase":"ready","activeItemId":"closing-comments","completedItemIds":["p1","study"],"schedule":$gateSchedule}""",
      """{"phase":"paused","activeItemId":"closing-comments","completedItemIds":["study"],"schedule":$gateSchedule}""",
      """{"phase":"media","activeItemId":"final-song","completedItemIds":["study","closing-comments"],"schedule":$gateSchedule}""",
      """{"phase":"running","activeItemId":"closing-comments","schedule":$gateSchedule}""",
    )) assertTrue(timeline, unlocked(timeline))
  }

  @Test
  fun guidedClosingOnlyWhenExpectedStep() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val meeting =
      """{"program":[{"id":"study","title":"Estudo","sectionKey":"life"}],
          "songs":[{"id":"song:153","number":153,"title":"Cântico 153"}]}"""
    fun kind(timeline: String) = guidedStep(context, state(timeline, meeting)).kind
    // Estudo contando / concluído com finais esperados: oferece finais.
    assertEquals(
      "closing",
      kind("""{"phase":"running","activeItemId":"study","expectedItemId":"closing-comments","completedItemIds":["p1"],"schedule":$gateSchedule}"""),
    )
    assertEquals(
      "closing",
      kind("""{"phase":"ready","activeItemId":"study","expectedItemId":"closing-comments","completedItemIds":["p1","study"],"schedule":$gateSchedule}"""),
    )
    // Finais já feitos, cântico final esperado: guiado é o cântico,
    // não reiniciar os finais (estudo concluído não prende o guiado).
    assertEquals(
      "song",
      kind("""{"phase":"ready","activeItemId":"closing-comments","expectedItemId":"final-song","completedItemIds":["p1","study","closing-comments"],"schedule":$gateSchedule}"""),
    )
    // Finais pulados de propósito (cântico esperado): idem.
    assertEquals(
      "song",
      kind("""{"phase":"ready","activeItemId":"final-song","expectedItemId":"final-song","completedItemIds":["p1","study"],"schedule":$gateSchedule}"""),
    )
  }

  @Test
  fun reportMatchesPcNumbers() {
    // Mesma reunião simulada do PC: planejado 3630s, real 3735s, +1:45.
    val schedule =
      """[{"id":"official-song:0:49","kind":"song","title":"Cântico 49","durationSeconds":200,"durationKnown":true},
          {"id":"opening-comments","kind":"opening","title":"x","durationSeconds":60,"durationKnown":true},
          {"id":"p1","kind":"part","title":"1. Tesouros","durationSeconds":600,"durationKnown":true},
          {"id":"p2","kind":"part","title":"2. Joias","durationSeconds":600,"durationKnown":true},
          {"id":"p3","kind":"part","title":"Estudo","durationSeconds":1800,"durationKnown":true},
          {"id":"official-song:1:153","kind":"song","title":"Cântico 153","durationSeconds":180,"durationKnown":true},
          {"id":"official-song:2:133","kind":"song","title":"Cântico 133","durationSeconds":190,"durationKnown":true},
          {"id":"pre-meeting-timer","kind":"timer","title":"Temporizador","durationSeconds":300,"durationKnown":true,"countsInPacing":false},
          {"id":"closing-comments-disabled","kind":"placeholder","title":"Comentários finais","durationSeconds":0,"durationKnown":false,"countsInPacing":false}]"""
    val text = buildMeetingReportText(
      state(
        """{"phase":"complete","schedule":$schedule,
            "completedItemIds":["opening-comments","official-song:0:49","p1","p2","p3","official-song:1:153","official-song:2:133"],
            "actualCompletedSeconds":3735,
            "actualSecondsByItemId":{"opening-comments":70,"official-song:0:49":195,"p1":660,"p2":540,"p3":1890,"official-song:1:153":180,"official-song:2:133":200}}""",
        meeting = """{"dateRange":"1–7 de dezembro"}""",
      )
    )
    val lines = text.lines()
    assertEquals("Relatório da reunião — 1–7 de dezembro", lines[0])
    assertEquals("Partes concluídas: 7 de 7", lines[1])
    assertEquals("Planejado (total): 60:30", lines[2])
    assertEquals("Planejado (concluído): 60:30", lines[3])
    assertEquals("Tempo real (concluído): 62:15", lines[4])
    assertEquals("Diferença (concluído): +1:45 (acima do planejado)", lines[5])
    assertTrue(lines.contains("- Comentários iniciais: planejado 1:00 · real 1:10 · +0:10 ✓"))
    assertTrue(lines.contains("- Estudo: planejado 30:00 · real 31:30 · +1:30 ✓"))
    assertFalse(text.contains("Temporizador"))
  }

  @Test
  fun reportUnknownPartialAndUnusedClosing() {
    val schedule =
      """[{"id":"song","kind":"song","title":"Cântico","durationSeconds":0,"durationKnown":false},
          {"id":"study","kind":"part","title":"Estudo","durationSeconds":1800,"durationKnown":true},
          {"id":"closing-comments","kind":"closing","title":"x","durationSeconds":180,"durationKnown":true}]"""
    // Em andamento: parcial fora dos totais; sem duração fora do delta.
    val running = buildMeetingReportText(
      state(
        """{"phase":"running","activeItemId":"study","segmentElapsedSeconds":900,
            "schedule":$schedule,"completedItemIds":["song"],
            "actualSecondsByItemId":{"song":200}}"""
      )
    )
    assertTrue(running.contains("Planejado (total): 33:00 (sem 1 item sem duração planejada)"))
    assertTrue(running.contains("- Cântico: planejado — · real 3:20 ✓"))
    assertTrue(running.contains("- Estudo: planejado 30:00 · real parcial 15:00 · Em andamento"))
    assertFalse(running.contains("Diferença"))
    // Reunião completa sem usar os finais: fora do planejado, "não usado".
    val complete = buildMeetingReportText(
      state(
        """{"phase":"complete","schedule":$schedule,
            "completedItemIds":["song","study"],
            "actualSecondsByItemId":{"song":200,"study":1800}}"""
      )
    )
    assertTrue(complete.contains("Planejado (total): 30:00 (sem 1 item sem duração planejada)"))
    assertTrue(complete.contains("- Comentários finais: planejado 3:00 · não usado"))
    // Sem reunião: vazio (UI mostra report_empty).
    assertEquals("", buildMeetingReportText(state("""{"phase":"idle","schedule":[]}""")))
  }

  @Test
  fun checklistFullTextAndFileName() {
    val checklist = buildChecklistText(
      JSONObject(
        """{"checkedAt":"2026-12-25T20:00:00Z",
            "checks":[{"label":"Mídia","status":"ok","detail":"tudo local"},
                      {"label":"OBS","status":"warning","detail":""}],
            "items":[{"title":"Cântico 49","status":"error","detail":"sem arquivo"}]}"""
      ),
      checkedAtLabel = "20:00",
    )
    assertEquals(
      listOf(
        "Checklist pré-reunião",
        "Verificado às 20:00",
        "- Mídia: Pronto — tudo local",
        "- OBS: Atenção",
        "- Cântico 49: Corrigir — sem arquivo",
      ),
      checklist.lines(),
    )
    assertEquals("", buildChecklistText(null))
    assertEquals("relatório\n\nchecklist", buildFullReportText("relatório", "checklist"))
    assertEquals("relatório", buildFullReportText("relatório", ""))
    assertEquals(
      "meetingpanel-relatorio-2026-12-25.txt",
      meetingReportFileName(false, 2026, 12, 25),
    )
    assertEquals(
      "meetingpanel-report-2026-01-05.txt",
      meetingReportFileName(true, 2026, 1, 5),
    )
  }
}
