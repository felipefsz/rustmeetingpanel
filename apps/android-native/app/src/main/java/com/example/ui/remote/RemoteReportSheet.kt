package com.example.ui.remote

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.print.pdf.PrintedPdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.MeetingReportTexts
import com.example.core.RemoteState
import com.example.core.buildChecklistText
import com.example.core.buildFullReportText
import com.example.core.buildMeetingReportText
import com.example.core.meetingReportFileName
import com.example.network.RemoteApi
import com.example.ui.appLocale
import com.example.ui.sheetCap
import com.example.ui.str
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.PanelRadius
import java.io.FileOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext

/**
 * Activity real p/ compartilhar/imprimir. NÃO usar o LocalContext
 * direto: com idioma forçado, ProvideAppLanguage troca o
 * LocalContext por createConfigurationContext() — contexto que NÃO
 * é Activity — e startActivity/PrintManager lançam
 * "Calling startActivity() from outside of an Activity context
 * requires FLAG_ACTIVITY_NEW_TASK". O erro caía no runCatching e o
 * aviso ficava atrás da folha modal: compartilhar/imprimir
 * pareciam mortos. O dono do ActivityResultRegistry é a Activity
 * (ProvideAppLanguage o repassa; rememberLauncher já depende dele).
 */
internal fun Context.findReportActivity(): Activity? =
  when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findReportActivity()
    else -> null
  }

/** Textos do relatório nos strings.xml (PT/EN), mesmos do PC. */
internal fun meetingReportTexts(context: Context): MeetingReportTexts =
  MeetingReportTexts(
    title = context.str(R.string.report_title),
    partsDone = { done, total -> context.str(R.string.report_parts_done, done, total) },
    plannedTotal = context.str(R.string.report_planned_total),
    plannedDone = context.str(R.string.report_planned_done),
    actualDone = context.str(R.string.report_actual_done),
    delta = context.str(R.string.report_delta),
    deltaOver = context.str(R.string.report_delta_over),
    deltaUnder = context.str(R.string.report_delta_under),
    deltaOnTime = context.str(R.string.report_delta_on_time),
    planned = context.str(R.string.report_planned),
    actual = context.str(R.string.report_actual),
    actualPartial = context.str(R.string.report_actual_partial),
    running = context.str(R.string.report_running),
    notUsed = context.str(R.string.report_not_used),
    openingTitle = context.str(R.string.report_opening_title),
    closingTitle = context.str(R.string.report_closing_title),
    unknownExcludedOne = context.str(R.string.report_unknown_one),
    unknownExcludedMany = { context.str(R.string.report_unknown_many, it) },
    checklistTitle = context.str(R.string.more_checklist),
    checkedAt = { context.str(R.string.report_checked_at, it) },
    checkFallback = context.str(R.string.more_check_fallback),
    statusOk = context.str(R.string.more_status_ready),
    statusWarning = context.str(R.string.more_status_attention),
    statusError = context.str(R.string.more_status_fix),
    statusUnknown = context.str(R.string.more_status_unverifiable),
  )

/**
 * Relatório da reunião (paridade PC): ao abrir, gera a prévia do estado
 * atual + checklist pré-reunião fresco (`/api/preflight`, como o
 * imprimir/exportar do PC; se falhar, sai só o relatório). A prévia é
 * um retrato fixo da abertura — SSE não muda o texto embaixo do dedo.
 * Ações: compartilhar (folha do Android), copiar, salvar .txt (SAF,
 * mesmo nome do PC) e imprimir (PrintManager, com prévia do sistema).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MeetingReportSheet(
  s: RemoteState,
  host: String,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val activity =
    (LocalActivityResultRegistryOwner.current as? Activity)
      ?: context.findReportActivity()
  val ext = LocalMeetingPanelColors.current
  val clipboard = LocalClipboardManager.current
  val scope = rememberCoroutineScope()
  val texts = remember(context) { meetingReportTexts(context) }
  // Retrato da abertura: não recompõe com o SSE ao vivo.
  val reportText = remember { buildMeetingReportText(s, texts) }
  var checklistText by remember { mutableStateOf("") }
  var generating by remember { mutableStateOf(true) }
  // Retorno DENTRO da folha: o toast global fica atrás do modal e
  // ninguém via sucesso/falha de copiar/salvar/compartilhar/imprimir.
  var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
  fun showFeedback(message: String, isError: Boolean = false) {
    feedback = message to isError
  }
  val fullText = buildFullReportText(reportText, checklistText)
  val hasReport = reportText.isNotBlank()
  val actionsEnabled = hasReport && !generating

  LaunchedEffect(host) {
    // Checklist fresco igual ao PC; offline/erro = só o relatório.
    // Teto curto: relatório não fica refém de um PC lento.
    withTimeoutOrNull(4_000) { RemoteApi().fetchJson(host, "/api/preflight") }
      ?.onSuccess { report ->
        val checkedAtLabel =
          runCatching {
            val instant = Instant.parse(report.optString("checkedAt"))
            DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM)
              .withLocale(appLocale(context))
              .withZone(ZoneId.systemDefault())
              .format(instant)
          }.getOrDefault("")
        checklistText = buildChecklistText(report, checkedAtLabel, texts)
      }
    generating = false
  }

  val saveLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
      if (uri == null) return@rememberLauncherForActivityResult
      val text = fullText
      scope.launch {
        val saved =
          withContext(Dispatchers.IO) {
            runCatching {
              context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write("$text\n".toByteArray(Charsets.UTF_8))
              } ?: error("sem saída")
            }.isSuccess
          }
        showFeedback(
          context.str(if (saved) R.string.report_saved else R.string.report_save_failed),
          isError = !saved,
        )
      }
    }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
  ) {
    Column(
      Modifier.fillMaxWidth().sheetCap().imePadding().verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp).padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
          context.str(R.string.report_eyebrow),
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.Bold,
          color = ext.tealAccent,
          modifier = Modifier.weight(1f),
        )
        if (generating && hasReport) {
          CircularProgressIndicator(Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text(
            context.str(R.string.report_generating),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
          )
        }
      }
      Text(context.str(R.string.report_title), style = MaterialTheme.typography.titleLarge)
      if (!hasReport) {
        Text(
          context.str(R.string.report_empty),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.testTag("more_report_empty"),
        )
      } else {
        Surface(
          shape = RoundedCornerShape(PanelRadius.card),
          color = MaterialTheme.colorScheme.surfaceVariant,
          modifier = Modifier.fillMaxWidth(),
        ) {
          SelectionContainer {
            Text(
              fullText,
              fontFamily = FontFamily.Monospace,
              fontSize = 13.sp,
              lineHeight = 18.sp,
              modifier =
                Modifier.heightIn(max = minOf(340.dp, (LocalConfiguration.current.screenHeightDp * 0.38f).dp).coerceAtLeast(160.dp))
                  .verticalScroll(rememberScrollState())
                  .padding(14.dp)
                  .testTag("more_report_preview"),
            )
          }
        }
        // Ações: 2×2 no normal; estreito/fonte grande empilha (rótulo
        // "Compartilhar" quebrava/desalinhava em meia largura).
        val reportActions: List<@Composable (Modifier) -> Unit> =
          listOf(
            { mod ->
              ReportActionButton(
                icon = Icons.Rounded.Share,
            label = context.str(R.string.report_share),
            testTag = "more_report_share",
            enabled = actionsEnabled,
            primary = true,
            modifier = mod,
          ) {
            feedback = null
            runCatching {
              val send =
                Intent(Intent.ACTION_SEND).apply {
                  type = "text/plain"
                  putExtra(Intent.EXTRA_SUBJECT, context.str(R.string.report_title))
                  putExtra(Intent.EXTRA_TITLE, context.str(R.string.report_title))
                  putExtra(Intent.EXTRA_TEXT, fullText)
                }
              val chooser =
                Intent.createChooser(send, context.str(R.string.report_share))
              // Activity de verdade (ver findReportActivity); sem ela
              // (preview/teste), NEW_TASK é o que o Android exige.
              if (activity == null) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
              (activity ?: context).startActivity(chooser)
              }.onFailure { showFeedback(context.str(R.string.report_share_failed), isError = true) }
              }
            },
            { mod ->
              ReportActionButton(
                icon = Icons.Rounded.ContentCopy,
            label = context.str(R.string.report_copy),
            testTag = "more_report_copy",
            enabled = actionsEnabled,
            primary = false,
            modifier = mod,
          ) {
            feedback = null
            runCatching { clipboard.setText(AnnotatedString(fullText)) }
              .onSuccess { showFeedback(context.str(R.string.report_copied)) }
                .onFailure { showFeedback(context.str(R.string.report_copy_failed), isError = true) }
              }
            },
            { mod ->
              ReportActionButton(
                icon = Icons.Rounded.SaveAlt,
            label = context.str(R.string.report_save),
            testTag = "more_report_save",
            enabled = actionsEnabled,
            primary = false,
            modifier = mod,
          ) {
            feedback = null
            val now = Calendar.getInstance()
            val english = appLocale(context).language == "en"
            runCatching {
              saveLauncher.launch(
                meetingReportFileName(
                  english,
                  now.get(Calendar.YEAR),
                  now.get(Calendar.MONTH) + 1,
                  now.get(Calendar.DAY_OF_MONTH),
                )
              )
              }.onFailure { showFeedback(context.str(R.string.report_save_failed), isError = true) }
              }
            },
            { mod ->
              ReportActionButton(
                icon = Icons.Rounded.Print,
            label = context.str(R.string.report_print),
            testTag = "more_report_print",
            enabled = actionsEnabled,
            primary = false,
            modifier = mod,
          ) {
            feedback = null
            runCatching {
              // PrintManager abre a prévia do sistema via
              // startActivity: precisa da Activity, não do contexto
              // localizado (ver findReportActivity).
              val printContext: Context = activity ?: context
              val printManager =
                printContext.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                  ?: error("sem PrintManager")
              printManager.print(
                context.str(R.string.report_title),
                ReportPrintAdapter(
                  printContext,
                  context.str(R.string.report_title),
                  fullText,
                ),
                null,
              )
              }.onFailure { showFeedback(context.str(R.string.report_print_failed), isError = true) }
              }
            },
          )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
          if (maxWidth < 340.dp || LocalDensity.current.fontScale > 1.3f) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
              reportActions.forEach { it(Modifier.fillMaxWidth()) }
            }
          } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                reportActions[0](Modifier.weight(1f).fillMaxHeight())
                reportActions[1](Modifier.weight(1f).fillMaxHeight())
              }
              Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                reportActions[2](Modifier.weight(1f).fillMaxHeight())
                reportActions[3](Modifier.weight(1f).fillMaxHeight())
              }
            }
          }
        }
      }
      // Feedback no rodapé (depois das ações, onde o olho pousa),
      // com ícone — sucesso/erro nunca só por cor.
      feedback?.let { (msg, isError) ->
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag("more_report_feedback"),
        ) {
          Icon(
            if (isError) Icons.Rounded.WarningAmber else Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = if (isError) MaterialTheme.colorScheme.error else ext.tealAccent,
            modifier = Modifier.size(20.dp),
          )
          Text(
            msg,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (isError) MaterialTheme.colorScheme.error else ext.tealAccent,
            modifier = Modifier.weight(1f),
          )
        }
      }
      Spacer(Modifier.height(2.dp))
    }
  }
}

@Composable
private fun ReportActionButton(
  icon: ImageVector,
  label: String,
  testTag: String,
  enabled: Boolean,
  primary: Boolean,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  val content: @Composable () -> Unit = {
    Icon(icon, contentDescription = null, modifier = Modifier.size(19.dp))
    Spacer(Modifier.width(8.dp))
    Text(label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
  if (primary) {
    Button(
      onClick = onClick,
      enabled = enabled,
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
      shape = RoundedCornerShape(PanelRadius.button),
      modifier = modifier.heightIn(min = 52.dp).testTag(testTag),
    ) { content() }
  } else {
    OutlinedButton(
      onClick = onClick,
      enabled = enabled,
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
      shape = RoundedCornerShape(PanelRadius.button),
      modifier = modifier.heightIn(min = 52.dp).testTag(testTag),
    ) { content() }
  }
}

/**
 * Impressão do relatório: texto monoespaçado paginado (quebra linhas
 * longas), tinta preta em branco em qualquer tema — igual à folha de
 * impressão do PC. A prévia é a do sistema de impressão do Android.
 */
internal class ReportPrintAdapter(
  private val context: Context,
  private val jobName: String,
  private val text: String,
) : PrintDocumentAdapter() {
  private var document: PrintedPdfDocument? = null
  private var pages: List<List<String>> = emptyList()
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
    document?.close()
    document = PrintedPdfDocument(context, newAttributes)
    attributes = newAttributes
    writtenOnce = false
    pages = paginate(newAttributes)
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
      document?.close()
      document = attributes?.let { PrintedPdfDocument(context, it) }
    }
    val doc = document
    if (doc == null) {
      callback.onWriteFailed(null)
      return
    }
    writtenOnce = true
    val paint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        textSize = FONT_SIZE_PT
        color = android.graphics.Color.BLACK
      }
    val written = mutableListOf<PageRange>()
    try {
      pages.forEachIndexed { index, lines ->
        if (cancellationSignal?.isCanceled == true) {
          callback.onWriteCancelled()
          return
        }
        if (!pageRanges.any { index in it.start..it.end }) return@forEachIndexed
        val page = doc.startPage(index)
        var y = MARGIN_PT + FONT_SIZE_PT
        for (line in lines) {
          page.canvas.drawText(line, MARGIN_PT, y, paint)
          y += LINE_HEIGHT_PT
        }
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
    document?.close()
    document = null
  }

  private fun paginate(attributes: PrintAttributes): List<List<String>> {
    val media = attributes.mediaSize ?: PrintAttributes.MediaSize.ISO_A4
    val pageWidthPt = media.widthMils / 1000f * 72f
    val pageHeightPt = media.heightMils / 1000f * 72f
    val paint =
      Paint().apply {
        typeface = Typeface.MONOSPACE
        textSize = FONT_SIZE_PT
      }
    val maxWidth = (pageWidthPt - 2 * MARGIN_PT).coerceAtLeast(72f)
    val wrapped = mutableListOf<String>()
    for (raw in text.split("\n")) {
      var rest = raw
      if (rest.isEmpty()) {
        wrapped += ""
        continue
      }
      while (rest.isNotEmpty()) {
        val count = paint.breakText(rest, true, maxWidth, null).coerceAtLeast(1)
        wrapped += rest.substring(0, count)
        rest = rest.substring(count)
      }
    }
    val linesPerPage =
      ((pageHeightPt - 2 * MARGIN_PT) / LINE_HEIGHT_PT).toInt().coerceAtLeast(1)
    return wrapped.chunked(linesPerPage).ifEmpty { listOf(emptyList()) }
  }

  private companion object {
    const val MARGIN_PT = 36f
    const val FONT_SIZE_PT = 10.5f
    const val LINE_HEIGHT_PT = 14.5f
  }
}
