package com.example.core

import org.json.JSONObject

/**
 * Frente C — gate dos comentários finais + relatório da reunião.
 *
 * Gate: espelho exato do servidor (`timeline::closing_comments_unlocked`),
 * do painel e do /remote: finais só com o estudo (segmento logo antes
 * deles) `running` ou concluído. Estudo pulado (cântico final
 * ativo/concluído, esperado depois dos finais), estudo só
 * preparado/pausado ou finais em `ready`/`paused` nunca liberam.
 * Finais já contando = liberado (idempotente).
 */
fun closingCommentsUnlocked(tl: RemoteTimeline): Boolean {
  if (tl.activeItemId == "closing-comments" && tl.phase == "running") return true
  val closingIdx = tl.schedule.indexOfFirst { it.id == "closing-comments" }
  if (closingIdx <= 0) return false
  val predecessorId = tl.schedule[closingIdx - 1].id
  if (predecessorId.isEmpty()) return false
  return (tl.activeItemId == predecessorId && tl.phase == "running") ||
    predecessorId in tl.completedItemIds
}

/** Textos do relatório: UI injeta os do strings.xml (PT/EN); default PT
 *  mantém a lógica pura testável em JVM sem Android. Mesmos textos do
 *  relatório do PC (`buildMeetingReportText` em panel.js). */
data class MeetingReportTexts(
  val title: String = "Relatório da reunião",
  val partsDone: (Int, Int) -> String = { done, total -> "Partes concluídas: $done de $total" },
  val plannedTotal: String = "Planejado (total)",
  val plannedDone: String = "Planejado (concluído)",
  val actualDone: String = "Tempo real (concluído)",
  val delta: String = "Diferença (concluído)",
  val deltaOver: String = "acima do planejado",
  val deltaUnder: String = "abaixo do planejado",
  val deltaOnTime: String = "no tempo planejado",
  val planned: String = "planejado",
  val actual: String = "real",
  val actualPartial: String = "real parcial",
  val running: String = "Em andamento",
  val notUsed: String = "não usado",
  val openingTitle: String = "Comentários iniciais",
  val closingTitle: String = "Comentários finais",
  val unknownExcludedOne: String = "sem 1 item sem duração planejada",
  val unknownExcludedMany: (Int) -> String = { "sem $it itens sem duração planejada" },
  val checklistTitle: String = "Checklist pré-reunião",
  val checkedAt: (String) -> String = { "Verificado às $it" },
  val checkFallback: String = "Verificação",
  val statusOk: String = "Pronto",
  val statusWarning: String = "Atenção",
  val statusError: String = "Corrigir",
  val statusUnknown: String = "Não verificável",
  // Folha impressa do PC (`buildPrintSheet` + CSS @media print):
  // meta, colunas da tabela e estados, mesmos textos do painel.
  val generatedAt: (String) -> String = { "Gerado em $it" },
  val columnPart: String = "Parte",
  val columnPlanned: String = "Planejado (min:s)",
  val columnActual: String = "Real (min:s)",
  val columnDelta: String = "Diferença (min:s)",
  val columnStatus: String = "Estado",
  // Cabeçalhos curtos só da PRÉVIA na tela (crítico design bloco
  // 36): "Planejado (min:s)" quebrava em 3 linhas na largura do
  // celular; PDF/impressão mantêm os cabeçalhos completos do PC.
  val columnPlannedShort: String = "Plan.",
  val columnActualShort: String = "Real",
  val columnDeltaShort: String = "Dif.",
  val statusDone: String = "Concluída",
  val statusPending: String = "Pendente",
  val checkColumn: String = "Verificação",
  val detailColumn: String = "Detalhe",
)

/**
 * Mesmo texto do PC (`buildMeetingReportText`): mesmos totais, mesma
 * exclusão de placeholders/temporizador (`countsInPacing=false`),
 * itens sem duração planejada fora do lado planejado/diferença,
 * finais não usados fora do planejado total quando a reunião acabou,
 * parte em andamento com tempo real parcial fora dos totais.
 * Vazio = sem reunião carregada (nada para relatar).
 */
fun buildMeetingReportText(
  s: RemoteState,
  texts: MeetingReportTexts = MeetingReportTexts(),
): String {
  val tl = s.timeline
  if (tl.schedule.isEmpty()) return ""
  val completed = tl.completedItemIds.toSet()
  val actualByItem = tl.actualSecondsByItemId
  fun secs(v: Int) = v.coerceAtLeast(0)
  fun fmt(v: Int) = "%d:%02d".format(secs(v) / 60, secs(v) % 60)
  fun signed(v: Int) = (if (v > 0) "+" else if (v < 0) "-" else "") + fmt(kotlin.math.abs(v))
  val reportSchedule = tl.schedule.filter { it.kind != "placeholder" && it.countsInPacing }
  val doneItems = reportSchedule.filter { it.id in completed }
  fun known(item: RemoteTimelineSegment) = item.durationKnown
  val unknownTotal = reportSchedule.count { !known(it) }
  val unknownDone = doneItems.count { !known(it) }
  fun unknownNote(count: Int) = when {
    count <= 0 -> ""
    count == 1 -> texts.unknownExcludedOne
    else -> texts.unknownExcludedMany(count)
  }
  val closingUnused =
    reportSchedule.any { it.id == "closing-comments" } &&
      "closing-comments" !in completed &&
      tl.activeItemId != "closing-comments"
  val plannedTotal =
    reportSchedule.filter { known(it) }
      .filter { !(closingUnused && tl.phase == "complete" && it.id == "closing-comments") }
      .sumOf { secs(it.durationSeconds) }
  val plannedDone = doneItems.filter { known(it) }.sumOf { secs(it.durationSeconds) }
  val hasItemActuals = reportSchedule.any { it.id in actualByItem }
  val actualDone =
    if (hasItemActuals) reportSchedule.sumOf { secs(actualByItem[it.id] ?: 0) }
    else secs(tl.actualCompletedSeconds)
  val comparable = doneItems.filter { known(it) }
  val canDelta = comparable.isNotEmpty() && (hasItemActuals || unknownDone == 0)
  val comparableActual =
    if (hasItemActuals) comparable.sumOf { secs(actualByItem[it.id] ?: 0) } else actualDone
  val delta = comparableActual - plannedDone
  val dateRange = s.meeting?.dateRange.orEmpty()
  val lines = mutableListOf(
    texts.title + if (dateRange.isNotEmpty()) " — $dateRange" else "",
    texts.partsDone(doneItems.size, reportSchedule.size),
    "${texts.plannedTotal}: ${fmt(plannedTotal)}" +
      if (unknownTotal > 0) " (${unknownNote(unknownTotal)})" else "",
    "${texts.plannedDone}: ${fmt(plannedDone)}" +
      if (unknownDone > 0 && !canDelta) " (${unknownNote(unknownDone)})" else "",
    "${texts.actualDone}: ${fmt(actualDone)}",
  )
  if (canDelta) {
    val note = when {
      delta > 0 -> texts.deltaOver
      delta < 0 -> texts.deltaUnder
      else -> texts.deltaOnTime
    }
    val excluded = if (unknownDone > 0) "; ${unknownNote(unknownDone)}" else ""
    lines += "${texts.delta}: ${signed(delta)} ($note$excluded)"
  }
  for (item in reportSchedule) {
    val planned = secs(item.durationSeconds)
    val plannedText = if (!item.durationKnown) "—" else fmt(planned)
    val title = when (item.id) {
      "closing-comments" -> texts.closingTitle
      "opening-comments" -> texts.openingTitle
      else -> item.title.ifBlank { item.id }
    }
    var line = "- $title: ${texts.planned} $plannedText"
    when {
      item.id in completed -> {
        if (item.id in actualByItem) {
          val actual = secs(actualByItem[item.id] ?: 0)
          line += " · ${texts.actual} ${fmt(actual)}"
          if (item.durationKnown) line += " · ${signed(actual - planned)}"
        }
        line += " ✓"
      }
      item.id == "closing-comments" && closingUnused && tl.phase == "complete" ->
        line += " · ${texts.notUsed}"
      item.id == tl.activeItemId && secs(tl.segmentElapsedSeconds) > 0 ->
        line += " · ${texts.actualPartial} ${fmt(tl.segmentElapsedSeconds)} · ${texts.running}"
    }
    lines += line
  }
  return lines.joinToString("\n")
}

/**
 * Checklist do `/api/preflight` no mesmo formato do PC
 * (`buildChecklistText`): título, verificado às, `- rótulo: estado — detalhe`.
 * Rótulo/detalhe vêm do servidor (`label`/`detail`); chaves i18n do PC
 * (`labelKey`/`detailKey`) não têm catálogo no app, então vale o texto
 * do servidor, como já faz a folha de prontidão da aba Mais.
 * [checkedAtLabel] já formatado pela UI (locale do aparelho).
 */
fun buildChecklistText(
  report: JSONObject?,
  checkedAtLabel: String = "",
  texts: MeetingReportTexts = MeetingReportTexts(),
): String {
  val rows = checklistRows(report, texts)
  if (rows.isEmpty()) return ""
  val lines = mutableListOf(texts.checklistTitle)
  if (checkedAtLabel.isNotBlank()) lines += texts.checkedAt(checkedAtLabel)
  for (row in rows) {
    lines += "- ${row.label}: ${row.statusLabel}" +
      if (row.detail.isNotBlank()) " — ${row.detail}" else ""
  }
  return lines.joinToString("\n")
}

/** Linha da tabela do checklist (folha impressa do PC). [statusKind]:
 *  `ok` | `warning` | `error` | `unknown` — cor é só pista extra. */
data class MeetingReportCheckRow(
  val label: String,
  val detail: String,
  val statusLabel: String,
  val statusKind: String,
)

fun checklistRows(
  report: JSONObject?,
  texts: MeetingReportTexts = MeetingReportTexts(),
): List<MeetingReportCheckRow> {
  if (report == null) return emptyList()
  val rows = mutableListOf<MeetingReportCheckRow>()
  for (key in listOf("checks", "items")) {
    val arr = report.optJSONArray(key) ?: continue
    for (i in 0 until arr.length()) {
      val entry = arr.optJSONObject(i) ?: continue
      val kind = when (entry.optString("status")) {
        "ok", "warning", "error" -> entry.optString("status")
        else -> "unknown"
      }
      rows += MeetingReportCheckRow(
        label = entry.optString("label").ifBlank { entry.optString("title") }
          .ifBlank { texts.checkFallback },
        detail = entry.optString("detail"),
        statusLabel = when (kind) {
          "ok" -> texts.statusOk
          "warning" -> texts.statusWarning
          "error" -> texts.statusError
          else -> texts.statusUnknown
        },
        statusKind = kind,
      )
    }
  }
  return rows
}

/** Relatório completo p/ compartilhar/salvar/imprimir: reunião +
 *  checklist, igual ao export .txt/impressão do PC. */
fun buildFullReportText(reportText: String, checklistText: String): String =
  listOf(reportText, checklistText).filter { it.isNotBlank() }.joinToString("\n\n")

/** Nome do arquivo salvo, igual ao PC: `meetingpanel-relatorio-AAAA-MM-DD.txt`
 *  (EN: `meetingpanel-report-...`). [year]/[month]/[day] locais do aparelho. */
fun meetingReportFileName(english: Boolean, year: Int, month: Int, day: Int): String {
  val stamp = "%04d-%02d-%02d".format(year, month, day)
  return if (english) "meetingpanel-report-$stamp.txt" else "meetingpanel-relatorio-$stamp.txt"
}

/** Mesmo nome do PC, formato principal do app: PDF com o layout da
 *  folha impressa (o .txt virou só o texto de copiar). */
fun meetingReportPdfFileName(english: Boolean, year: Int, month: Int, day: Int): String =
  meetingReportFileName(english, year, month, day).removeSuffix(".txt") + ".pdf"

/** Linha da tabela de partes da folha impressa do PC
 *  (`buildPrintSheet`): planejado/real/diferença em `min:s` (ou `—`),
 *  diferença com sinal e [deltaOver] p/ a cor (vermelho acima, verde
 *  abaixo; sinal já diz, cor é pista extra), estado concluída/em
 *  andamento/pendente. */
data class MeetingReportRow(
  val title: String,
  val planned: String,
  val actual: String,
  val delta: String,
  /** true = acima (vermelho), false = abaixo (verde), null = sem cor. */
  val deltaOver: Boolean?,
  val statusLabel: String,
)

/**
 * Documento do relatório com o MESMO layout da folha impressa do PC:
 * título (+ data), meta (congregação · gerado em), resumo, tabela
 * Parte/Planejado/Real/Diferença/Estado e, se houver, checklist
 * pré-reunião (Verificação/Detalhe/Estado). Prévia, PDF,
 * compartilhamento e impressão desenham ESTE documento — nunca o
 * texto puro. Resumo vem das linhas do [buildMeetingReportText]
 * (igual ao PC, que lê o resumo do mesmo builder): números não
 * divergem entre copiar e imprimir.
 */
data class MeetingReportDocument(
  val title: String,
  val meta: String,
  val summary: List<String>,
  val rows: List<MeetingReportRow>,
  val checklistTitle: String,
  val checklistMeta: String,
  val checklistRows: List<MeetingReportCheckRow>,
)

/**
 * Monta o [MeetingReportDocument]; null = sem reunião carregada.
 * Tabela segue a folha do PC, com um desvio deliberado: temporizador
 * e placeholders ficam fora (como no resumo/texto), em vez de
 * aparecerem como linha "Pendente" — no PC a tabela lê o schedule
 * cru e o resumo exclui, então os dois discordam lá.
 * [generatedAtLabel]/[checkedAtLabel] já formatados pela UI (locale
 * do aparelho); [congregation] é o nome da congregação ativa.
 */
fun buildMeetingReportDocument(
  s: RemoteState,
  congregation: String = "",
  generatedAtLabel: String = "",
  checklist: JSONObject? = null,
  checkedAtLabel: String = "",
  texts: MeetingReportTexts = MeetingReportTexts(),
): MeetingReportDocument? {
  val reportText = buildMeetingReportText(s, texts)
  if (reportText.isBlank()) return null
  val tl = s.timeline
  val completed = tl.completedItemIds.toSet()
  val actualByItem = tl.actualSecondsByItemId
  fun secs(v: Int) = v.coerceAtLeast(0)
  fun fmt(v: Int) = "%d:%02d".format(secs(v) / 60, secs(v) % 60)
  val lines = reportText.lines()
  val summary = lines.drop(1).takeWhile { !it.startsWith("- ") }
  val rows = tl.schedule
    .filter { it.kind != "placeholder" && it.countsInPacing }
    .map { item ->
      val done = item.id in completed
      val running = !done && item.id == tl.activeItemId &&
        secs(tl.segmentElapsedSeconds) > 0
      val hasActual = done && item.id in actualByItem
      val planned = secs(item.durationSeconds)
      val deltaSeconds =
        if (hasActual && item.durationKnown) secs(actualByItem[item.id] ?: 0) - planned
        else null
      MeetingReportRow(
        title = when (item.id) {
          "closing-comments" -> texts.closingTitle
          "opening-comments" -> texts.openingTitle
          else -> item.title.ifBlank { item.id }
        },
        planned = if (!item.durationKnown) "—" else fmt(planned),
        actual = when {
          hasActual -> fmt(actualByItem[item.id] ?: 0)
          running -> fmt(tl.segmentElapsedSeconds)
          else -> "—"
        },
        delta = deltaSeconds?.let { delta ->
          (if (delta > 0) "+" else if (delta < 0) "-" else "") +
            fmt(kotlin.math.abs(delta))
        } ?: "—",
        deltaOver = deltaSeconds?.let { if (it == 0) null else it > 0 },
        statusLabel = when {
          done -> texts.statusDone
          running -> texts.running
          else -> texts.statusPending
        },
      )
    }
  val checkRows = checklistRows(checklist, texts)
  return MeetingReportDocument(
    title = lines.first(),
    meta = listOf(
      congregation,
      if (generatedAtLabel.isNotBlank()) texts.generatedAt(generatedAtLabel) else "",
    ).filter { it.isNotBlank() }.joinToString(" · "),
    summary = summary,
    rows = rows,
    checklistTitle = if (checkRows.isEmpty()) "" else texts.checklistTitle,
    checklistMeta = if (checkRows.isNotEmpty() && checkedAtLabel.isNotBlank()) {
      texts.checkedAt(checkedAtLabel)
    } else {
      ""
    },
    checklistRows = checkRows,
  )
}
