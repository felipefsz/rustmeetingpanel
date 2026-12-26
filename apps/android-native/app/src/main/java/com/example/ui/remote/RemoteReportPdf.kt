package com.example.ui.remote

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.pdf.PrintedPdfDocument
import com.example.core.MeetingReportDocument
import com.example.core.MeetingReportTexts
import java.io.ByteArrayOutputStream
import java.io.FileOutputStream

/**
 * Folha do relatório desenhada igual à impressão do PC
 * (`#printSheet` em panel.css: A4, margem 16mm×14mm, 11pt/1.45
 * sans, título 17pt, seção 13pt, meta #333, tabela com régua
 * .5pt #bbb / cabeçalho 1pt #111, números à direita, diferença
 * vermelha #9c1c1c acima / verde #14532d abaixo, checklist com
 * atenção #7a4d00 e erro #9c1c1c — tinta escura em branco em
 * qualquer tema). O mesmo desenho alimenta o PDF de
 * compartilhar/salvar e o PrintManager: layout idêntico nos três,
 * sem dependência nova (PdfDocument/PrintedPdfDocument do Android).
 *
 * Layout é uma lista de operações por página (texto/régua), então
 * dá p/ contar páginas p/ o PrintManager e testar sem renderizar.
 */
internal sealed interface ReportDrawOp {
  data class Text(
    val text: String,
    val x: Float,
    val baselineY: Float,
    val sizePt: Float,
    val bold: Boolean,
    val color: Int,
    val alignRight: Boolean,
  ) : ReportDrawOp

  data class Rule(
    val x1: Float,
    val x2: Float,
    val y: Float,
    val widthPt: Float,
    val color: Int,
  ) : ReportDrawOp
}

// Cores/medidas da folha do PC (panel.css @media print).
internal object ReportSheetStyle {
  const val INK = 0xFF111111.toInt()
  const val META = 0xFF333333.toInt()
  const val RULE = 0xFFBBBBBB.toInt()
  const val OVER = 0xFF9C1C1C.toInt()
  const val UNDER = 0xFF14532D.toInt()
  const val WARNING = 0xFF7A4D00.toInt()
  const val BODY_PT = 11f
  const val TITLE_PT = 17f
  const val SECTION_PT = 13f
  const val LINE_HEIGHT = 1.45f
  const val MARGIN_X_PT = 14f * 72f / 25.4f // 14mm
  const val MARGIN_Y_PT = 16f * 72f / 25.4f // 16mm
  const val CELL_PAD_X_PT = 2f * 72f / 25.4f // 2mm
  const val CELL_PAD_Y_PT = 1.6f * 72f / 25.4f // 1.6mm
  const val A4_WIDTH_PT = 595
  const val A4_HEIGHT_PT = 842
}

private fun reportPaint(sizePt: Float, bold: Boolean): Paint =
  Paint(Paint.ANTI_ALIAS_FLAG).apply {
    typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    textSize = sizePt
  }

private fun textWidth(paint: Paint, text: String): Float {
  val measured = paint.measureText(text)
  // Sem fonte real (teste JVM/Robolectric) measureText pode vir 0:
  // estima p/ a quebra de linha nunca travar nem estourar a página.
  return if (measured > 0f) measured else text.length * paint.textSize * 0.55f
}

/** Quebra por palavras; palavra maior que a coluna quebra por letra. */
internal fun wrapReportText(text: String, paint: Paint, maxWidth: Float): List<String> {
  if (text.isEmpty()) return listOf("")
  val limit = maxWidth.coerceAtLeast(paint.textSize)
  val lines = mutableListOf<String>()
  var current = ""
  fun push(word: String) {
    var rest = word
    while (textWidth(paint, rest) > limit && rest.length > 1) {
      var count = rest.length - 1
      while (count > 1 && textWidth(paint, rest.substring(0, count)) > limit) count--
      lines += rest.substring(0, count)
      rest = rest.substring(count)
    }
    current = rest
  }
  for (word in text.split(" ")) {
    if (word.isEmpty()) continue
    val candidate = if (current.isEmpty()) word else "$current $word"
    if (textWidth(paint, candidate) <= limit) {
      current = candidate
    } else {
      if (current.isNotEmpty()) lines += current
      current = ""
      push(word)
    }
  }
  if (current.isNotEmpty() || lines.isEmpty()) lines += current
  return lines
}

/**
 * Área útil da página em pt (origem no canto da folha). Na
 * impressão vem do `pageContentRect` do papel/margens escolhidos
 * (PrintedPdfDocument: mídia menos margens mínimas) — crítico eng.
 * bloco 36: desenhar na mídia inteira cortava a folha em
 * impressora com margem física maior que a da folha do PC.
 */
internal data class ReportContentRect(
  val leftPt: Float,
  val topPt: Float,
  val rightPt: Float,
  val bottomPt: Float,
)

private class ReportLayouter(
  pageWidthPt: Float,
  pageHeightPt: Float,
  contentRect: ReportContentRect? = null,
) {
  val pages = mutableListOf<MutableList<ReportDrawOp>>(mutableListOf())
  // Interseção da caixa de margens da folha do PC com a área útil
  // real do papel: vale a margem MAIOR dos dois lados.
  private val left =
    maxOf(ReportSheetStyle.MARGIN_X_PT, contentRect?.leftPt ?: 0f)
  private val top =
    maxOf(ReportSheetStyle.MARGIN_Y_PT, contentRect?.topPt ?: 0f)
  private val right =
    minOf(
      pageWidthPt - ReportSheetStyle.MARGIN_X_PT,
      contentRect?.rightPt ?: pageWidthPt,
    ).coerceAtLeast(left + 72f)
  private val bottom =
    minOf(
      pageHeightPt - ReportSheetStyle.MARGIN_Y_PT,
      contentRect?.bottomPt ?: pageHeightPt,
    ).coerceAtLeast(top + 72f)
  val contentWidth: Float get() = right - left
  val pageContentHeight: Float get() = bottom - top
  var y = top
    private set
  val atTop: Boolean get() = y <= top + 0.5f

  fun newPage() {
    pages.add(mutableListOf())
    y = top
  }

  /** Garante [height] na página atual (vira se não couber e já
   *  houver conteúdo); altura maior que a página é tratada por quem
   *  desenha em pedaços (linhas da tabela quebram entre páginas). */
  fun ensure(height: Float) {
    if (y + height > bottom && !atTop) newPage()
  }

  /** Altura de um bloco de texto quebrado na largura cheia. */
  fun blockHeight(text: String, sizePt: Float, bold: Boolean = false): Float =
    wrapReportText(text, reportPaint(sizePt, bold), contentWidth).size *
      sizePt * ReportSheetStyle.LINE_HEIGHT

  fun gap(height: Float) {
    y += height
  }

  private fun baseline(top: Float, paint: Paint, lineHeight: Float): Float {
    val metrics = paint.fontMetrics
    val textHeight = metrics.descent - metrics.ascent
    return if (textHeight > 0f) {
      top + (lineHeight - textHeight) / 2f - metrics.ascent
    } else {
      top + paint.textSize * 0.9f
    }
  }

  /** Bloco de texto quebrado na largura cheia (título/meta/resumo). */
  fun block(
    text: String,
    sizePt: Float,
    bold: Boolean = false,
    color: Int = ReportSheetStyle.INK,
  ) {
    val paint = reportPaint(sizePt, bold)
    val lineHeight = sizePt * ReportSheetStyle.LINE_HEIGHT
    for (line in wrapReportText(text, paint, contentWidth)) {
      ensure(lineHeight)
      pages.last() += ReportDrawOp.Text(
        line, left, baseline(y, paint, lineHeight), sizePt, bold, color, false,
      )
      y += lineHeight
    }
  }

  /**
   * Tabela igual à do PC: cabeçalho negrito com régua 1pt #111
   * (repete a cada página, como o `thead` do PC), linhas com régua
   * .5pt #bbb, células com respiro 1.6mm×2mm, colunas numéricas à
   * direita sem quebrar no meio do número (nowrap do PC).
   */
  fun table(
    headers: List<String>,
    fractions: List<Float>,
    numericColumns: Set<Int>,
    rows: List<List<Cell>>,
  ) {
    val widths = fractions.map { it * contentWidth }.toMutableList()
    // Coluna numérica é nowrap no PC (cabeçalho incluso): se o
    // cabeçalho/valor não cabe na fração, a coluna cresce tirando
    // espaço da coluna larga (parte/detalhe), nunca quebra o número.
    for (column in numericColumns) {
      val headerPaint = reportPaint(ReportSheetStyle.BODY_PT, bold = true)
      var needed = textWidth(headerPaint, headers[column])
      for (row in rows) {
        val paint = reportPaint(ReportSheetStyle.BODY_PT, row[column].bold)
        needed = maxOf(needed, textWidth(paint, row[column].text))
      }
      needed += 2 * ReportSheetStyle.CELL_PAD_X_PT
      if (needed > widths[column]) {
        val donor = widths.indices
          .filter { it !in numericColumns }
          .maxByOrNull { widths[it] }
        if (donor != null) {
          val taken = minOf(needed - widths[column], widths[donor] / 2f)
          widths[column] += taken
          widths[donor] -= taken
        }
      }
    }
    fun cellLines(cell: Cell, column: Int): List<String> {
      val paint = reportPaint(ReportSheetStyle.BODY_PT, cell.bold)
      val available = widths[column] - 2 * ReportSheetStyle.CELL_PAD_X_PT
      return if (column in numericColumns) {
        listOf(cell.text)
      } else {
        wrapReportText(cell.text, paint, available)
      }
    }
    fun rowHeight(cells: List<Cell>): Float {
      val maxLines = cells.indices.maxOfOrNull { cellLines(cells[it], it).size } ?: 1
      return maxLines * ReportSheetStyle.BODY_PT * ReportSheetStyle.LINE_HEIGHT +
        2 * ReportSheetStyle.CELL_PAD_Y_PT
    }
    val lineHeight = ReportSheetStyle.BODY_PT * ReportSheetStyle.LINE_HEIGHT
    /**
     * Desenha uma linha em pedaços por página (crítico eng. bloco
     * 36): linha normal não quebra (break-inside: avoid do PC),
     * mas linha MAIOR que a página quebra entre páginas — antes
     * transbordava/clipava o resto. Ao virar no meio de uma linha
     * de dados, o cabeçalho repete antes da continuação.
     * [repeatHeader] null = é o próprio cabeçalho.
     */
    fun drawRow(
      cells: List<Cell>,
      ruleWidth: Float,
      ruleColor: Int,
      repeatHeader: (() -> Unit)? = null,
    ) {
      val linesByCell = cells.indices.map { cellLines(cells[it], it) }
      val totalLines = linesByCell.maxOfOrNull { it.size } ?: 1
      var drawnLines = 0
      while (drawnLines < totalLines) {
        val remaining = totalLines - drawnLines
        val remainingHeight =
          remaining * lineHeight + 2 * ReportSheetStyle.CELL_PAD_Y_PT
        if (y + remainingHeight > bottom && !atTop) {
          // Não cabe aqui: vira a página — salvo se nem numa página
          // nova couber (linha > página: desenha o pedaço que cabe
          // aqui mesmo em vez de deixar a página em branco).
          if (remainingHeight <= pageContentHeight) {
            newPage()
            repeatHeader?.invoke()
            continue
          }
        }
        if (bottom - y < 2 * ReportSheetStyle.CELL_PAD_Y_PT + lineHeight && !atTop) {
          newPage()
          repeatHeader?.invoke()
          continue
        }
        val capacity =
          ((bottom - y - 2 * ReportSheetStyle.CELL_PAD_Y_PT) / lineHeight)
            .toInt()
            .coerceAtLeast(1)
        val chunkLines = minOf(remaining, capacity)
        val chunkTop = y
        var x = left
        cells.forEachIndexed { column, cell ->
          val paint = reportPaint(ReportSheetStyle.BODY_PT, cell.bold)
          val cellChunk =
            linesByCell[column].drop(drawnLines).take(chunkLines)
          cellChunk.forEachIndexed { index, line ->
            val alignRight = column in numericColumns
            pages.last() += ReportDrawOp.Text(
              text = line,
              x = if (alignRight) {
                x + widths[column] - ReportSheetStyle.CELL_PAD_X_PT
              } else {
                x + ReportSheetStyle.CELL_PAD_X_PT
              },
              baselineY = baseline(
                chunkTop + ReportSheetStyle.CELL_PAD_Y_PT + index * lineHeight,
                paint,
                lineHeight,
              ),
              sizePt = ReportSheetStyle.BODY_PT,
              bold = cell.bold,
              color = cell.color,
              alignRight = alignRight,
            )
          }
          x += widths[column]
        }
        y = chunkTop + chunkLines * lineHeight +
          2 * ReportSheetStyle.CELL_PAD_Y_PT
        drawnLines += chunkLines
        // Régua só no fim da linha (pedaço intermediário continua
        // na página seguinte, com cabeçalho repetido).
        if (drawnLines >= totalLines) {
          pages.last() += ReportDrawOp.Rule(left, right, y, ruleWidth, ruleColor)
        } else {
          newPage()
          repeatHeader?.invoke()
        }
      }
    }
    val headerCells = headers.map { Cell(it, bold = true) }
    fun drawHeader() = drawRow(headerCells, ruleWidth = 1f, ruleColor = ReportSheetStyle.INK)
    // Keep-with-next (crítico eng. bloco 36): cabeçalho nunca fica
    // órfão no fim da página — garante cabeçalho + 1ª linha juntos
    // (ou o pedaço inicial dela, se ela for maior que a página).
    val firstRowHeight = rows.firstOrNull()?.let { rowHeight(it) } ?: 0f
    ensure(
      rowHeight(headerCells) +
        minOf(firstRowHeight, pageContentHeight - rowHeight(headerCells))
          .coerceAtLeast(0f),
    )
    drawHeader()
    for (row in rows) {
      drawRow(
        row,
        ruleWidth = 0.5f,
        ruleColor = ReportSheetStyle.RULE,
        repeatHeader = ::drawHeader,
      )
    }
  }

  data class Cell(
    val text: String,
    val bold: Boolean = false,
    val color: Int = ReportSheetStyle.INK,
  )
}

/** Desenha o documento nas medidas da página (pt), folha do PC. */
internal fun layoutMeetingReport(
  document: MeetingReportDocument,
  texts: MeetingReportTexts,
  pageWidthPt: Float = ReportSheetStyle.A4_WIDTH_PT.toFloat(),
  pageHeightPt: Float = ReportSheetStyle.A4_HEIGHT_PT.toFloat(),
  contentRect: ReportContentRect? = null,
): List<List<ReportDrawOp>> {
  val layout = ReportLayouter(pageWidthPt, pageHeightPt, contentRect)
  val mm = 72f / 25.4f
  layout.block(document.title, ReportSheetStyle.TITLE_PT, bold = true)
  layout.gap(2f * mm)
  if (document.meta.isNotBlank()) {
    layout.block(document.meta, ReportSheetStyle.BODY_PT, color = ReportSheetStyle.META)
    layout.gap(4f * mm)
  }
  for (line in document.summary) layout.block(line, ReportSheetStyle.BODY_PT)
  if (document.summary.isNotEmpty()) layout.gap(4f * mm)
  layout.table(
    headers = listOf(
      texts.columnPart,
      texts.columnPlanned,
      texts.columnActual,
      texts.columnDelta,
      texts.columnStatus,
    ),
    fractions = listOf(0.34f, 0.16f, 0.13f, 0.17f, 0.20f),
    numericColumns = setOf(1, 2, 3),
    rows = document.rows.map { row ->
      listOf(
        ReportLayouter.Cell(row.title),
        ReportLayouter.Cell(row.planned),
        ReportLayouter.Cell(row.actual),
        ReportLayouter.Cell(
          row.delta,
          bold = row.deltaOver != null,
          color = when (row.deltaOver) {
            true -> ReportSheetStyle.OVER
            false -> ReportSheetStyle.UNDER
            null -> ReportSheetStyle.INK
          },
        ),
        ReportLayouter.Cell(row.statusLabel),
      )
    },
  )
  if (document.checklistRows.isNotEmpty()) {
    // Keep-with-next (crítico eng. bloco 36): título da seção +
    // meta + cabeçalho da tabela + 1ª linha nunca se separam no
    // fim da página (título órfão com a tabela na página seguinte).
    val sectionHeadHeight =
      7f * mm +
        layout.blockHeight(document.checklistTitle, ReportSheetStyle.SECTION_PT, bold = true) +
        2f * mm +
        if (document.checklistMeta.isNotBlank()) {
          layout.blockHeight(document.checklistMeta, ReportSheetStyle.BODY_PT) + 4f * mm
        } else {
          0f
        }
    val tableHeadHeight =
      ReportSheetStyle.BODY_PT * ReportSheetStyle.LINE_HEIGHT +
        2 * ReportSheetStyle.CELL_PAD_Y_PT
    layout.ensure(sectionHeadHeight + 2 * tableHeadHeight)
    if (!layout.atTop) layout.gap(7f * mm)
    layout.block(document.checklistTitle, ReportSheetStyle.SECTION_PT, bold = true)
    layout.gap(2f * mm)
    if (document.checklistMeta.isNotBlank()) {
      layout.block(
        document.checklistMeta,
        ReportSheetStyle.BODY_PT,
        color = ReportSheetStyle.META,
      )
      layout.gap(4f * mm)
    }
    layout.table(
      headers = listOf(texts.checkColumn, texts.detailColumn, texts.columnStatus),
      fractions = listOf(0.30f, 0.48f, 0.22f),
      numericColumns = emptySet(),
      rows = document.checklistRows.map { row ->
        listOf(
          ReportLayouter.Cell(row.label),
          ReportLayouter.Cell(row.detail),
          ReportLayouter.Cell(
            row.statusLabel,
            bold = row.statusKind == "error" || row.statusKind == "warning",
            color = when (row.statusKind) {
              "error" -> ReportSheetStyle.OVER
              "warning" -> ReportSheetStyle.WARNING
              else -> ReportSheetStyle.INK
            },
          ),
        )
      },
    )
  }
  return layout.pages
}

private fun drawReportPage(canvas: Canvas, ops: List<ReportDrawOp>) {
  canvas.drawColor(Color.WHITE)
  for (op in ops) {
    when (op) {
      is ReportDrawOp.Text -> {
        val paint = reportPaint(op.sizePt, op.bold).apply {
          color = op.color
          textAlign = if (op.alignRight) Paint.Align.RIGHT else Paint.Align.LEFT
        }
        canvas.drawText(op.text, op.x, op.baselineY, paint)
      }
      is ReportDrawOp.Rule -> {
        val paint = Paint().apply {
          color = op.color
          strokeWidth = op.widthPt
        }
        canvas.drawLine(op.x1, op.y, op.x2, op.y, paint)
      }
    }
  }
}

/** PDF A4 do relatório (compartilhar/salvar), mesmo layout da folha. */
internal fun meetingReportPdfBytes(
  document: MeetingReportDocument,
  texts: MeetingReportTexts,
): ByteArray {
  val pages = layoutMeetingReport(document, texts)
  val pdf = PdfDocument()
  try {
    pages.forEachIndexed { index, ops ->
      val info = PdfDocument.PageInfo.Builder(
        ReportSheetStyle.A4_WIDTH_PT,
        ReportSheetStyle.A4_HEIGHT_PT,
        index + 1,
      ).create()
      val page = pdf.startPage(info)
      drawReportPage(page.canvas, ops)
      pdf.finishPage(page)
    }
    val out = ByteArrayOutputStream()
    pdf.writeTo(out)
    return out.toByteArray()
  } finally {
    pdf.close()
  }
}

/**
 * Impressão do relatório: a MESMA folha do PC (título, meta, resumo,
 * tabela de partes e checklist), paginada no papel escolhido, com
 * cabeçalho da tabela repetido — não mais texto monoespaçado. A
 * prévia é a do sistema de impressão do Android.
 */
internal class ReportPrintAdapter(
  private val context: Context,
  private val jobName: String,
  private val document: MeetingReportDocument,
  private val texts: MeetingReportTexts,
) : PrintDocumentAdapter() {
  private var printed: PrintedPdfDocument? = null
  private var pages: List<List<ReportDrawOp>> = emptyList()
  private var attributes: PrintAttributes? = null
  private var writtenOnce = false

  override fun onLayout(
    oldAttributes: PrintAttributes?,
    newAttributes: PrintAttributes,
    cancellationSignal: CancellationSignal?,
    callback: LayoutResultCallback,
    extras: Bundle?,
  ) {
    if (cancellationSignal?.isCanceled == true) {
      callback.onLayoutCancelled()
      return
    }
    // Layout pode repetir (troca de papel/orientação na prévia):
    // fecha o documento anterior em vez de vazar um por layout.
    printed?.close()
    printed = PrintedPdfDocument(context, newAttributes)
    attributes = newAttributes
    writtenOnce = false
    val media = newAttributes.mediaSize ?: PrintAttributes.MediaSize.ISO_A4
    val pageWidthPt = media.widthMils / 1000f * 72f
    val pageHeightPt = media.heightMils / 1000f * 72f
    // Área útil real do papel (pageContentRect do PrintedPdfDocument
    // = mídia menos margens mínimas da impressora): o layout respeita
    // essa caixa além das margens da folha do PC, senão impressora
    // com margem física maior cortava texto/réguas (bloco 36).
    val minMargins = newAttributes.minMargins
    val contentRect =
      minMargins?.let {
        ReportContentRect(
          leftPt = it.leftMils / 1000f * 72f,
          topPt = it.topMils / 1000f * 72f,
          rightPt = pageWidthPt - it.rightMils / 1000f * 72f,
          bottomPt = pageHeightPt - it.bottomMils / 1000f * 72f,
        )
      }
    pages = layoutMeetingReport(
      document,
      texts,
      pageWidthPt = pageWidthPt,
      pageHeightPt = pageHeightPt,
      contentRect = contentRect,
    )
    val info =
      PrintDocumentInfo.Builder(jobName)
        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
        .setPageCount(pages.size.coerceAtLeast(1))
        .build()
    callback.onLayoutFinished(info, oldAttributes != newAttributes)
  }

  override fun onWrite(
    pageRanges: Array<out PageRange>,
    destination: ParcelFileDescriptor,
    cancellationSignal: CancellationSignal?,
    callback: WriteResultCallback,
  ) {
    // onWrite pode repetir sem novo layout (outro intervalo): PDF
    // novo por escrita, senão as páginas duplicam no documento.
    if (writtenOnce) {
      printed?.close()
      printed = attributes?.let { PrintedPdfDocument(context, it) }
    }
    val doc = printed
    if (doc == null) {
      callback.onWriteFailed(null)
      return
    }
    writtenOnce = true
    val written = mutableListOf<PageRange>()
    try {
      pages.forEachIndexed { index, ops ->
        if (cancellationSignal?.isCanceled == true) {
          callback.onWriteCancelled()
          return
        }
        if (!pageRanges.any { index in it.start..it.end }) return@forEachIndexed
        val page = doc.startPage(index)
        drawReportPage(page.canvas, ops)
        doc.finishPage(page)
        written += PageRange(index, index)
      }
      FileOutputStream(destination.fileDescriptor).use { doc.writeTo(it) }
      callback.onWriteFinished(written.toTypedArray())
    } catch (error: Exception) {
      callback.onWriteFailed(error.message)
    }
    // Não fecha aqui: o sistema pode chamar onWrite de novo p/ outro
    // intervalo de páginas; quem fecha é onFinish.
  }

  override fun onFinish() {
    printed?.close()
    printed = null
  }
}
