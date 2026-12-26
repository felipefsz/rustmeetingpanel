package com.example

import com.example.core.MeetingReportTexts
import com.example.core.RemoteState
import com.example.core.buildMeetingReportDocument
import com.example.core.meetingReportPdfFileName
import com.example.ui.remote.ReportDrawOp
import com.example.ui.remote.ReportSheetStyle
import com.example.ui.remote.ReportContentRect
import com.example.ui.remote.layoutMeetingReport
import com.example.ui.remote.writeReportPdfToCache
import java.io.File
import java.nio.file.Files
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Bloco 36 (frente A): relatório do app com o MESMO layout da folha
 * impressa do PC (título/meta/resumo/tabela/checklist), não txt puro.
 * Documento estruturado + desenho da folha (PDF/impressão) provados
 * aqui; números são os mesmos da reunião simulada da Frente C.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco36ReportTest {

  private fun state(timeline: String, meeting: String = "{}") =
    RemoteState.parse(
      """{"operation":{"timeline":$timeline},"meeting":$meeting}"""
    )

  private val schedule =
    """[{"id":"official-song:0:49","kind":"song","title":"Cântico 49","durationSeconds":200,"durationKnown":true},
        {"id":"opening-comments","kind":"opening","title":"x","durationSeconds":60,"durationKnown":true},
        {"id":"p1","kind":"part","title":"1. Tesouros","durationSeconds":600,"durationKnown":true},
        {"id":"p2","kind":"part","title":"2. Joias","durationSeconds":600,"durationKnown":true},
        {"id":"p3","kind":"part","title":"Estudo","durationSeconds":1800,"durationKnown":true},
        {"id":"official-song:1:153","kind":"song","title":"Cântico 153","durationSeconds":180,"durationKnown":true},
        {"id":"pre-meeting-timer","kind":"timer","title":"Temporizador","durationSeconds":300,"durationKnown":true,"countsInPacing":false},
        {"id":"closing-comments-disabled","kind":"placeholder","title":"Comentários finais","durationSeconds":0,"durationKnown":false,"countsInPacing":false}]"""

  private fun document() = buildMeetingReportDocument(
    state(
      """{"phase":"running","activeItemId":"official-song:1:153","segmentElapsedSeconds":90,
          "schedule":$schedule,
          "completedItemIds":["opening-comments","official-song:0:49","p1","p2","p3"],
          "actualSecondsByItemId":{"opening-comments":70,"official-song:0:49":195,"p1":660,"p2":540,"p3":1800}}""",
      meeting = """{"dateRange":"1–7 de dezembro"}""",
    ),
    congregation = "Pacajus",
    generatedAtLabel = "26/12/2026 18:40",
    checklist = JSONObject(
      """{"checks":[{"label":"Mídia","status":"ok","detail":"tudo local"},
                    {"label":"OBS","status":"warning","detail":""}],
          "items":[{"title":"Cântico 49","status":"error","detail":"sem arquivo"}]}"""
    ),
    checkedAtLabel = "18:35",
  )!!

  @Test
  fun documentMatchesPcPrintSheet() {
    val doc = document()
    assertEquals("Relatório da reunião — 1–7 de dezembro", doc.title)
    assertEquals("Pacajus · Gerado em 26/12/2026 18:40", doc.meta)
    // Resumo igual ao do texto/PC, sem as linhas "- parte".
    assertEquals("Partes concluídas: 5 de 6", doc.summary.first())
    assertTrue(doc.summary.none { it.startsWith("- ") })
    // Temporizador/placeholder fora da tabela (resumo e tabela batem).
    assertEquals(6, doc.rows.size)
    assertTrue(doc.rows.none { it.title == "Temporizador" })
    val opening = doc.rows[1]
    assertEquals("Comentários iniciais", opening.title)
    assertEquals("1:00", opening.planned)
    assertEquals("1:10", opening.actual)
    assertEquals("+0:10", opening.delta)
    assertEquals(true, opening.deltaOver)
    assertEquals("Concluída", opening.statusLabel)
    val under = doc.rows[3] // p2: 9:00 de 10:00
    assertEquals("-1:00", under.delta)
    assertEquals(false, under.deltaOver)
    val onTime = doc.rows[4] // estudo no tempo: sem cor
    assertEquals("0:00", onTime.delta)
    assertNull(onTime.deltaOver)
    val running = doc.rows[5] // cântico em andamento: parcial, sem delta
    assertEquals("1:30", running.actual)
    assertEquals("—", running.delta)
    assertEquals("Em andamento", running.statusLabel)
    // Checklist na mesma folha.
    assertEquals("Checklist pré-reunião", doc.checklistTitle)
    assertEquals("Verificado às 18:35", doc.checklistMeta)
    assertEquals(listOf("ok", "warning", "error"), doc.checklistRows.map { it.statusKind })
    assertEquals("Cântico 49", doc.checklistRows[2].label)
    assertEquals("Corrigir", doc.checklistRows[2].statusLabel)
    // Sem reunião: sem documento (UI mostra report_empty).
    assertNull(buildMeetingReportDocument(state("""{"phase":"idle","schedule":[]}""")))
    assertEquals(
      "meetingpanel-relatorio-2026-12-26.pdf",
      meetingReportPdfFileName(false, 2026, 12, 26),
    )
    assertEquals(
      "meetingpanel-report-2026-01-05.pdf",
      meetingReportPdfFileName(true, 2026, 1, 5),
    )
  }

  @Test
  fun sheetLayoutDrawsPcTableWithColors() {
    val pages = layoutMeetingReport(document(), MeetingReportTexts())
    assertTrue(pages.isNotEmpty())
    val texts = pages.flatten().filterIsInstance<ReportDrawOp.Text>()
    val drawn = texts.map { it.text }
    // Título, meta, resumo, cabeçalhos e checklist desenhados.
    for (expected in listOf(
      "Relatório da reunião — 1–7 de dezembro",
      "Pacajus · Gerado em 26/12/2026 18:40",
      "Parte", "Planejado (min:s)", "Real (min:s)", "Diferença (min:s)", "Estado",
      "Comentários iniciais", "Concluída", "Em andamento",
      "Checklist pré-reunião", "Verificação", "Detalhe", "Corrigir", "Atenção",
    )) assertTrue(expected, drawn.contains(expected))
    // Diferença colorida igual ao PC: vermelho acima, verde abaixo,
    // negrito; atenção âmbar, erro vermelho.
    val over = texts.first { it.text == "+0:10" }
    assertEquals(ReportSheetStyle.OVER, over.color)
    assertTrue(over.bold)
    assertTrue(over.alignRight)
    val under = texts.first { it.text == "-1:00" }
    assertEquals(ReportSheetStyle.UNDER, under.color)
    assertTrue(under.bold)
    assertEquals(
      ReportSheetStyle.WARNING,
      texts.first { it.text == "Atenção" }.color,
    )
    assertEquals(
      ReportSheetStyle.OVER,
      texts.first { it.text == "Corrigir" }.color,
    )
    // Réguas da tabela: cabeçalho forte (1pt #111) + linhas .5pt #bbb.
    val rules = pages.flatten().filterIsInstance<ReportDrawOp.Rule>()
    assertTrue(rules.any { it.widthPt == 1f && it.color == ReportSheetStyle.INK })
    assertTrue(rules.any { it.widthPt == 0.5f && it.color == ReportSheetStyle.RULE })
    // Nada de texto puro monoespaçado: nenhum "- parte: planejado".
    assertFalse(drawn.any { it.startsWith("- ") })
  }

  @Test
  fun sheetLayoutPaginatesLongMeetingWithRepeatedHeader() {
    val manyParts = (1..60).joinToString(",") { i ->
      """{"id":"p$i","kind":"part","title":"Parte número $i com título bem comprido para quebrar","durationSeconds":600,"durationKnown":true}"""
    }
    val doc = buildMeetingReportDocument(
      state(
        """{"phase":"complete","schedule":[$manyParts],
            "completedItemIds":[${(1..60).joinToString(",") { "\"p$it\"" }}],
            "actualSecondsByItemId":{${(1..60).joinToString(",") { "\"p$it\":600" }}}}"""
      )
    )!!
    val pages = layoutMeetingReport(doc, MeetingReportTexts())
    assertTrue("páginas=${pages.size}", pages.size > 1)
    // Cabeçalho da tabela repete em toda página (thead do PC).
    for (page in pages) {
      val drawn = page.filterIsInstance<ReportDrawOp.Text>().map { it.text }
      assertTrue(drawn.contains("Parte"))
      assertTrue(drawn.contains("Estado"))
    }
  }

  @Test
  fun layoutRespectsPrinterContentRect() {
    // Impressora com margem física de 72pt (1"): nada desenha fora
    // da área útil, mesmo a folha do PC pedindo margem menor.
    val pages = layoutMeetingReport(
      document(),
      MeetingReportTexts(),
      contentRect = ReportContentRect(72f, 72f, 595f - 72f, 842f - 72f),
    )
    val texts = pages.flatten().filterIsInstance<ReportDrawOp.Text>()
    assertTrue(texts.isNotEmpty())
    assertTrue(texts.all { it.x >= 72f && it.baselineY <= 842f - 72f + 20f })
    val rules = pages.flatten().filterIsInstance<ReportDrawOp.Rule>()
    assertTrue(rules.all { it.x1 >= 72f && it.x2 <= 595f - 72f })
  }

  @Test
  fun hugeRowSplitsAcrossPagesWithRepeatedHeader() {
    // Linha maior que a página (detalhe gigante no checklist):
    // quebra entre páginas com cabeçalho repetido, sem clipar.
    val hugeDetail = (1..400).joinToString(" ") { "palavra$it" }
    val doc = buildMeetingReportDocument(
      state(
        """{"phase":"complete","schedule":$schedule,
            "completedItemIds":["p1"],
            "actualSecondsByItemId":{"p1":600}}"""
      ),
      checklist = JSONObject(
        """{"checks":[{"label":"Mídia","status":"error","detail":"$hugeDetail"}]}"""
      ),
    )!!
    val pages = layoutMeetingReport(doc, MeetingReportTexts())
    assertTrue("páginas=${pages.size}", pages.size > 2)
    val drawn = pages.flatten().filterIsInstance<ReportDrawOp.Text>().map { it.text }
    // Começo e fim do detalhe gigante aparecem (nada clipado).
    assertTrue(drawn.any { it.contains("palavra1") })
    assertTrue(drawn.any { it.contains("palavra400") })
    // Cabeçalho do checklist repete nas páginas da continuação.
    val headerPages =
      pages.count { page ->
        page.filterIsInstance<ReportDrawOp.Text>().any { it.text == "Verificação" }
      }
    assertTrue("headerPages=$headerPages", headerPages >= 2)
    // Nenhum texto abaixo da margem inferior da folha A4.
    val bottomLimit = 842f - ReportSheetStyle.MARGIN_Y_PT + 20f
    assertTrue(
      pages.flatten().filterIsInstance<ReportDrawOp.Text>()
        .all { it.baselineY <= bottomLimit },
    )
  }

  @Test
  fun sharePdfCacheWriteIsUniqueAtomicAndPrunes() {
    val dir = Files.createTempDirectory("reports").toFile()
    try {
      // Velhos: um além da idade, vários além do teto de 8.
      val now = System.currentTimeMillis()
      File(dir, "velho.pdf").apply {
        writeBytes(byteArrayOf(1))
        setLastModified(now - 8L * 24 * 60 * 60 * 1000)
      }
      repeat(10) { i ->
        File(dir, "antigo$i.pdf").apply {
          writeBytes(byteArrayOf(1))
          setLastModified(now - (i + 1) * 60_000L)
        }
      }
      val first = writeReportPdfToCache(dir, "meetingpanel-relatorio-2026-12-26.pdf", byteArrayOf(9, 9), now)
      val second = writeReportPdfToCache(dir, "meetingpanel-relatorio-2026-12-26.pdf", byteArrayOf(8), now)
      // Nome único por compartilhamento, conteúdo íntegro, sem .tmp.
      assertTrue(first.name != second.name)
      assertEquals(listOf<Byte>(9, 9), first.readBytes().toList())
      assertTrue(dir.listFiles()!!.none { it.name.endsWith(".tmp") })
      // Poda: velho (>7d) fora e total limitado (8 antigos + novos).
      assertFalse(File(dir, "velho.pdf").exists())
      assertTrue(dir.listFiles()!!.size <= 10)
      assertTrue(first.exists() && second.exists())
    } finally {
      dir.deleteRecursively()
    }
  }
}
