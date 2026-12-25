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
  if (report == null) return ""
  val entries = mutableListOf<JSONObject>()
  for (key in listOf("checks", "items")) {
    val arr = report.optJSONArray(key) ?: continue
    for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { entries += it }
  }
  if (entries.isEmpty()) return ""
  val lines = mutableListOf(texts.checklistTitle)
  if (checkedAtLabel.isNotBlank()) lines += texts.checkedAt(checkedAtLabel)
  for (entry in entries) {
    val label =
      entry.optString("label").ifBlank { entry.optString("title") }
        .ifBlank { texts.checkFallback }
    val status = when (entry.optString("status")) {
      "ok" -> texts.statusOk
      "warning" -> texts.statusWarning
      "error" -> texts.statusError
      else -> texts.statusUnknown
    }
    val detail = entry.optString("detail")
    lines += "- $label: $status" + if (detail.isNotBlank()) " — $detail" else ""
  }
  return lines.joinToString("\n")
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
