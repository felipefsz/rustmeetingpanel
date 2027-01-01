package com.example.ui.remote

import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream

internal data class HistoryPdfLabels(
  val title: String,
  val eyebrow: String,
  val congregationPrefix: String,
  val generatedAt: String,
  val averageLabel: String,
  val meetingsCount: String,
  val aheadLabel: String,
  val onTrackLabel: String,
  val behindLabel: String,
  val unknownLabel: String,
  val trendHeader: String,
  val topBehindHeader: String,
  val topBehindSub: (Int, String) -> String,
  val recentHeader: String,
  val colMeeting: String,
  val colPlanned: String,
  val colActual: String,
  val colDelta: String,
  val weekPrefix: String,
  val pageFooter: (Int, Int) -> String,
)

private const val PDF_PAGE_W = 595
private const val PDF_PAGE_H = 842
private const val PDF_MARGIN_X = 36f
private const val PDF_CONTENT_W = PDF_PAGE_W - PDF_MARGIN_X * 2f

private val PdfTeal = Color.rgb(42, 107, 119)
private val PdfInk = Color.rgb(29, 32, 33)
private val PdfMuted = Color.rgb(102, 98, 93)
private val PdfHairline = Color.rgb(217, 213, 207)
private val PdfSoft = Color.rgb(246, 245, 242)
private val PdfGreen = Color.rgb(79, 128, 91)
private val PdfAmber = Color.rgb(166, 122, 46)
private val PdfWine = Color.rgb(148, 41, 36)

internal fun estimateHistoryPdfPages(
  entryCount: Int,
  topBehindCount: Int,
): Int {
  val headerCost = 220f + if (topBehindCount > 0) 28f + topBehindCount * 20f else 0f
  val firstPageRows = ((PDF_PAGE_H - 72f - headerCost) / 24f).toInt().coerceAtLeast(1)
  val remaining = (entryCount - firstPageRows).coerceAtLeast(0)
  val perNextPage = ((PDF_PAGE_H - 120f) / 24f).toInt().coerceAtLeast(1)
  return 1 + if (remaining > 0) (remaining + perNextPage - 1) / perNextPage else 0
}

/**
 * Gera relatório editorial A4 de histórico e ritmo usando `PdfDocument` nativo
 * (sem dependências externas, sem tokens, IPs ou segredos).
 */
internal fun renderHistoryPdfBytes(
  entries: List<MeetingHistoryEntry>,
  summary: MeetingHistoryAggregate,
  topBehind: List<BehindPartInsight>,
  congregationLabel: String,
  toleranceSeconds: Int,
  labels: HistoryPdfLabels,
): ByteArray {
  val doc = PdfDocument()
  val paint = Paint(Paint.ANTI_ALIAS_FLAG)
  val totalPagesEstimate = estimateHistoryPdfPages(entries.size, topBehind.size)

  var pageNumber = 1
  var page = doc.startPage(PdfDocument.PageInfo.Builder(PDF_PAGE_W, PDF_PAGE_H, pageNumber).create())
  var canvas = page.canvas
  var y = 40f

  fun drawFooter() {
    paint.style = Paint.Style.STROKE
    paint.color = PdfHairline
    paint.strokeWidth = 0.8f
    canvas.drawLine(PDF_MARGIN_X, PDF_PAGE_H - 42f, PDF_PAGE_W - PDF_MARGIN_X, PDF_PAGE_H - 42f, paint)
    paint.style = Paint.Style.FILL
    paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    paint.textSize = 8.5f
    paint.color = PdfMuted
    paint.textAlign = Paint.Align.LEFT
    canvas.drawText(labels.title, PDF_MARGIN_X, PDF_PAGE_H - 26f, paint)
    paint.textAlign = Paint.Align.RIGHT
    canvas.drawText(
      labels.pageFooter(pageNumber, totalPagesEstimate),
      PDF_PAGE_W - PDF_MARGIN_X,
      PDF_PAGE_H - 26f,
      paint,
    )
    paint.textAlign = Paint.Align.LEFT
  }

  fun startNextPage() {
    drawFooter()
    doc.finishPage(page)
    pageNumber += 1
    page = doc.startPage(PdfDocument.PageInfo.Builder(PDF_PAGE_W, PDF_PAGE_H, pageNumber).create())
    canvas = page.canvas
    y = 44f
  }

  fun drawTableHeader() {
    paint.style = Paint.Style.FILL
    paint.color = PdfSoft
    canvas.drawRect(PDF_MARGIN_X, y, PDF_PAGE_W - PDF_MARGIN_X, y + 22f, paint)
    paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    paint.textSize = 8.5f
    paint.color = PdfMuted
    paint.textAlign = Paint.Align.LEFT
    canvas.drawText(labels.colMeeting, PDF_MARGIN_X + 8f, y + 14.5f, paint)
    paint.textAlign = Paint.Align.RIGHT
    canvas.drawText(labels.colPlanned, PDF_PAGE_W - PDF_MARGIN_X - 166f, y + 14.5f, paint)
    canvas.drawText(labels.colActual, PDF_PAGE_W - PDF_MARGIN_X - 96f, y + 14.5f, paint)
    canvas.drawText(labels.colDelta, PDF_PAGE_W - PDF_MARGIN_X - 8f, y + 14.5f, paint)
    paint.textAlign = Paint.Align.LEFT
    y += 22f
  }

  // Barra editorial superior
  paint.style = Paint.Style.FILL
  paint.color = PdfTeal
  canvas.drawRect(0f, 0f, PDF_PAGE_W.toFloat(), 8f, paint)

  // Cabeçalho
  paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
  paint.textSize = 8.5f
  paint.color = PdfTeal
  canvas.drawText(labels.eyebrow, PDF_MARGIN_X, y + 10f, paint)
  y += 14f

  paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
  paint.textSize = 18f
  paint.color = PdfInk
  canvas.drawText(labels.title, PDF_MARGIN_X, y + 18f, paint)
  y += 24f

  paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
  paint.textSize = 9.5f
  paint.color = PdfMuted
  val meta =
    buildList {
      if (congregationLabel.isNotBlank()) add("${labels.congregationPrefix}: $congregationLabel")
      if (labels.generatedAt.isNotBlank()) add(labels.generatedAt)
    }.joinToString(" · ")
  if (meta.isNotBlank()) {
    canvas.drawText(meta, PDF_MARGIN_X, y + 11f, paint)
    y += 18f
  } else {
    y += 6f
  }

  // Cartão de resumo KPI
  val summaryRect = RectF(PDF_MARGIN_X, y, PDF_PAGE_W - PDF_MARGIN_X, y + 66f)
  paint.style = Paint.Style.FILL
  paint.color = PdfSoft
  canvas.drawRoundRect(summaryRect, 8f, 8f, paint)
  paint.style = Paint.Style.STROKE
  paint.color = PdfHairline
  paint.strokeWidth = 0.8f
  canvas.drawRoundRect(summaryRect, 8f, 8f, paint)

  paint.style = Paint.Style.FILL
  val avgColor =
    when (summary.averageTone) {
      PacingTone.ON_TRACK -> PdfGreen
      PacingTone.AHEAD -> PdfAmber
      PacingTone.BEHIND -> PdfWine
      PacingTone.UNKNOWN -> PdfMuted
    }
  val avgDeltaText =
    if (summary.measuredMeetings > 0) formatSignedDelta(summary.averageDeltaSeconds) else "—"
  val avgToneText =
    when (summary.averageTone) {
      PacingTone.ON_TRACK -> labels.onTrackLabel
      PacingTone.AHEAD -> labels.aheadLabel
      PacingTone.BEHIND -> labels.behindLabel
      PacingTone.UNKNOWN -> labels.unknownLabel
    }

  paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
  paint.textSize = 8.5f
  paint.color = PdfMuted
  canvas.drawText(labels.averageLabel.uppercase(), PDF_MARGIN_X + 14f, y + 19f, paint)

  paint.textSize = 20f
  paint.color = avgColor
  canvas.drawText(avgDeltaText, PDF_MARGIN_X + 14f, y + 43f, paint)

  paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
  paint.textSize = 9f
  paint.color = PdfMuted
  canvas.drawText("$avgToneText · ${labels.meetingsCount}", PDF_MARGIN_X + 14f, y + 57f, paint)

  val statsX = PDF_MARGIN_X + PDF_CONTENT_W * 0.56f
  val statItems =
    listOf(
      Triple(labels.aheadLabel, summary.aheadCount.toString(), PdfAmber),
      Triple(labels.onTrackLabel, summary.onTrackCount.toString(), PdfGreen),
      Triple(labels.behindLabel, summary.behindCount.toString(), PdfWine),
    )
  statItems.forEachIndexed { idx, (lbl, count, color) ->
    val colX = statsX + idx * 74f
    paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    paint.textSize = 15f
    paint.color = color
    canvas.drawText(count, colX, y + 36f, paint)
    paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    paint.textSize = 8f
    paint.color = PdfMuted
    canvas.drawText(lbl, colX, y + 50f, paint)
  }
  y += 82f

  // Partes que mais atrasaram (se houver)
  if (topBehind.isNotEmpty()) {
    paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    paint.textSize = 10f
    paint.color = PdfInk
    canvas.drawText(labels.topBehindHeader, PDF_MARGIN_X, y + 10f, paint)
    y += 18f
    topBehind.forEach { insight ->
      paint.style = Paint.Style.FILL
      paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
      paint.textSize = 9f
      paint.color = PdfInk
      val safeTitle = ellipsizeText(insight.title, paint, PDF_CONTENT_W - 140f)
      canvas.drawText("• $safeTitle", PDF_MARGIN_X + 4f, y + 12f, paint)
      paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
      paint.color = PdfWine
      paint.textAlign = Paint.Align.RIGHT
      canvas.drawText(
        labels.topBehindSub(insight.occurrences, formatSignedDelta(insight.avgOverSeconds)),
        PDF_PAGE_W - PDF_MARGIN_X - 4f,
        y + 12f,
        paint,
      )
      paint.textAlign = Paint.Align.LEFT
      y += 18f
    }
    y += 10f
  }

  // Tabela de reuniões
  paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
  paint.textSize = 10f
  paint.color = PdfInk
  canvas.drawText(labels.recentHeader, PDF_MARGIN_X, y + 10f, paint)
  y += 18f
  drawTableHeader()

  entries.forEach { entry ->
    if (y + 24f > PDF_PAGE_H - 54f) {
      startNextPage()
      drawTableHeader()
    }
    val delta = computePacingDelta(entry.plannedSeconds, entry.actualSeconds, toleranceSeconds)
    val deltaColor =
      when (delta.tone) {
        PacingTone.ON_TRACK -> PdfGreen
        PacingTone.AHEAD -> PdfAmber
        PacingTone.BEHIND -> PdfWine
        PacingTone.UNKNOWN -> PdfMuted
      }
    val rowTitle =
      entry.dateRange.ifBlank { entry.date }.ifBlank {
        if (entry.week > 0) "${labels.weekPrefix}${entry.week}" else "—"
      }
    val subProfile = entry.profileName.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()

    paint.style = Paint.Style.FILL
    paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    paint.textSize = 9f
    paint.color = PdfInk
    canvas.drawText(
      ellipsizeText(rowTitle + subProfile, paint, PDF_CONTENT_W - 235f),
      PDF_MARGIN_X + 8f,
      y + 15f,
      paint,
    )
    paint.textAlign = Paint.Align.RIGHT
    paint.color = PdfMuted
    canvas.drawText(
      if (entry.plannedSeconds > 0) formatCompactDuration(entry.plannedSeconds) else "—",
      PDF_PAGE_W - PDF_MARGIN_X - 166f,
      y + 15f,
      paint,
    )
    canvas.drawText(
      if (entry.actualSeconds > 0) formatCompactDuration(entry.actualSeconds) else "—",
      PDF_PAGE_W - PDF_MARGIN_X - 96f,
      y + 15f,
      paint,
    )
    paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    paint.color = deltaColor
    canvas.drawText(
      if (delta.tone == PacingTone.UNKNOWN) "—" else formatSignedDelta(delta.deltaSeconds),
      PDF_PAGE_W - PDF_MARGIN_X - 8f,
      y + 15f,
      paint,
    )
    paint.textAlign = Paint.Align.LEFT

    paint.style = Paint.Style.STROKE
    paint.color = PdfHairline
    paint.strokeWidth = 0.5f
    canvas.drawLine(PDF_MARGIN_X, y + 23f, PDF_PAGE_W - PDF_MARGIN_X, y + 23f, paint)
    y += 24f
  }

  drawFooter()
  doc.finishPage(page)

  val out = ByteArrayOutputStream()
  return try {
    doc.writeTo(out)
    out.toByteArray()
  } finally {
    doc.close()
  }
}

private fun ellipsizeText(text: String, paint: Paint, maxWidth: Float): String {
  if (paint.measureText(text) <= maxWidth) return text
  val ellipsis = "…"
  var end = text.length
  while (end > 1 && paint.measureText(text.substring(0, end) + ellipsis) > maxWidth) {
    end -= 1
  }
  return text.substring(0, end).trimEnd() + ellipsis
}

