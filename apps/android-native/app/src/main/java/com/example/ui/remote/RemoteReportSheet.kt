package com.example.ui.remote

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.print.PrintManager
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.R
import com.example.core.MeetingReportDocument
import com.example.core.MeetingReportTexts
import com.example.core.RemoteState
import com.example.core.buildChecklistText
import com.example.core.buildFullReportText
import com.example.core.buildMeetingReportDocument
import com.example.core.buildMeetingReportText
import com.example.core.meetingReportPdfFileName
import com.example.network.RemoteApi
import com.example.ui.appLocale
import com.example.ui.sheetCap
import com.example.ui.str
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.PanelRadius
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Calendar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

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
    generatedAt = { context.str(R.string.report_generated_at, it) },
    columnPart = context.str(R.string.report_column_part),
    columnPlanned = context.str(R.string.report_column_planned),
    columnActual = context.str(R.string.report_column_actual),
    columnDelta = context.str(R.string.report_column_delta),
    columnStatus = context.str(R.string.report_column_status),
    columnPlannedShort = context.str(R.string.report_column_planned_short),
    columnActualShort = context.str(R.string.report_column_actual_short),
    columnDeltaShort = context.str(R.string.report_column_delta_short),
    statusDone = context.str(R.string.report_status_done),
    statusPending = context.str(R.string.report_status_pending),
    checkColumn = context.str(R.string.report_check_column),
    detailColumn = context.str(R.string.report_detail_column),
  )

/**
 * PDF de compartilhar no cache (crítico eng. bloco 36): nome ÚNICO
 * por compartilhamento (dois relatórios no mesmo dia não se
 * sobrescrevem enquanto o app destino ainda lê o anterior),
 * escrita ATÔMICA (temporário + rename no mesmo diretório: quem
 * recebe nunca abre PDF pela metade) e poda de `cache/reports`
 * (mais de 7 dias ou além dos 8 mais novos saem; o recém-escrito
 * nunca é podado).
 */
internal fun writeReportPdfToCache(
  dir: File,
  fileName: String,
  bytes: ByteArray,
  nowMs: Long = System.currentTimeMillis(),
): File {
  dir.mkdirs()
  val unique =
    fileName.removeSuffix(".pdf") + "-" + nowMs.toString(36) + "-" +
      java.util.UUID.randomUUID().toString().take(8) + ".pdf"
  val target = File(dir, unique)
  val temp = File(dir, ".$unique.tmp")
  try {
    java.io.FileOutputStream(temp).use { out ->
      out.write(bytes)
      out.flush()
      out.fd.sync()
    }
    if (!temp.renameTo(target)) error("rename do PDF falhou")
  } catch (error: Throwable) {
    temp.delete()
    throw error
  }
  val maxAgeMs = 7L * 24 * 60 * 60 * 1000
  dir.listFiles()
    ?.filter { it.isFile && it != target }
    ?.sortedByDescending { it.lastModified() }
    ?.forEachIndexed { index, file ->
      if (index >= 8 || nowMs - file.lastModified() > maxAgeMs) file.delete()
    }
  return target
}

/**
 * Relatório da reunião (paridade PC): ao abrir, gera a prévia do estado
 * atual + checklist pré-reunião fresco (`/api/preflight`, como o
 * imprimir/exportar do PC; se falhar, sai só o relatório). A prévia é
 * um retrato fixo da abertura — SSE não muda o relatório embaixo do
 * dedo — e é a FOLHA do PC (título, meta, resumo, tabela de partes,
 * checklist), não texto puro. Ações: compartilhar PDF, copiar texto
 * (secundário), salvar PDF (SAF, mesmo nome do PC) e imprimir a
 * mesma folha (PrintManager, com prévia do sistema).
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
  val clipboard = remember(context) { context.getSystemService(ClipboardManager::class.java) }
  val scope = rememberCoroutineScope()
  val texts = remember(context) { meetingReportTexts(context) }
  // Retrato da abertura: não recompõe com o SSE ao vivo.
  val snapshot = remember { s }
  val reportText = remember { buildMeetingReportText(snapshot, texts) }
  var checklistJson by remember { mutableStateOf<JSONObject?>(null) }
  var checkedAtLabel by remember { mutableStateOf("") }
  var generating by remember { mutableStateOf(true) }
  // Meta da folha igual ao PC: congregação ativa · gerado em (abertura).
  val congregation = remember {
    snapshot.activeProfile?.congregationName?.ifBlank { snapshot.activeProfile?.name }
      .orEmpty()
  }
  val generatedAtLabel = remember {
    runCatching {
      DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM)
        .withLocale(appLocale(context))
        .withZone(ZoneId.systemDefault())
        .format(Instant.now())
    }.getOrDefault("")
  }
  val document = remember(checklistJson, checkedAtLabel) {
    buildMeetingReportDocument(
      snapshot,
      congregation = congregation,
      generatedAtLabel = generatedAtLabel,
      checklist = checklistJson,
      checkedAtLabel = checkedAtLabel,
      texts = texts,
    )
  }
  val checklistText = remember(checklistJson, checkedAtLabel) {
    buildChecklistText(checklistJson, checkedAtLabel, texts)
  }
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
        checkedAtLabel =
          runCatching {
            val instant = Instant.parse(report.optString("checkedAt"))
            DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM)
              .withLocale(appLocale(context))
              .withZone(ZoneId.systemDefault())
              .format(instant)
          }.getOrDefault("")
        checklistJson = report
      }
    generating = false
  }

  // Documento capturado no clique: o PDF salvo é o que estava na
  // prévia, mesmo se o checklist chegar enquanto o SAF está aberto.
  var saveDocument by remember { mutableStateOf<MeetingReportDocument?>(null) }
  val saveLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
      if (uri == null) return@rememberLauncherForActivityResult
      val doc = saveDocument ?: document
      scope.launch {
        val saved =
          withContext(Dispatchers.IO) {
            runCatching {
              val checkedDoc = checkNotNull(doc)
              context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(meetingReportPdfBytes(checkedDoc, texts))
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
        // Prévia = a folha do PC (papel branco, tinta escura em
        // qualquer tema). Sem rolagem própria (crítico design
        // bloco 36: rolagem dupla folha×prévia prendia o dedo,
        // pior em paisagem) — quem rola é a folha modal inteira.
        // Papel com borda/sombra suaves p/ destacar do fundo claro.
        document?.let { doc ->
          Surface(
            shape = RoundedCornerShape(PanelRadius.card),
            color = Color.White,
            border = BorderStroke(1.dp, ext.hairline),
            shadowElevation = 3.dp,
            modifier = Modifier.fillMaxWidth(),
          ) {
            SelectionContainer {
              ReportPreview(
                document = doc,
                texts = texts,
                modifier =
                  Modifier.padding(16.dp)
                    .testTag("more_report_preview"),
              )
            }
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
            val doc = document
            if (doc == null) {
              showFeedback(context.str(R.string.report_share_failed), isError = true)
            } else {
              scope.launch {
                runCatching {
                  val now = Calendar.getInstance()
                  val fileName = meetingReportPdfFileName(
                    appLocale(context).language == "en",
                    now.get(Calendar.YEAR),
                    now.get(Calendar.MONTH) + 1,
                    now.get(Calendar.DAY_OF_MONTH),
                  )
                  // PDF no cache + FileProvider: quem recebe abre a
                  // folha bonita, não um .txt (copiar texto é o botão
                  // secundário ao lado).
                  val uri = withContext(Dispatchers.IO) {
                    val dir = File(context.cacheDir, "reports").apply { mkdirs() }
                    val file =
                      writeReportPdfToCache(dir, fileName, meetingReportPdfBytes(doc, texts))
                    FileProvider.getUriForFile(
                      context,
                      "${context.packageName}.reportfileprovider",
                      file,
                    )
                  }
                  val send =
                    Intent(Intent.ACTION_SEND).apply {
                      type = "application/pdf"
                      putExtra(Intent.EXTRA_SUBJECT, doc.title)
                      putExtra(Intent.EXTRA_TITLE, doc.title)
                      putExtra(Intent.EXTRA_STREAM, uri)
                      clipData = ClipData.newRawUri(doc.title, uri)
                      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                  val chooser =
                    Intent.createChooser(send, context.str(R.string.report_share))
                  chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                  // Activity de verdade (ver findReportActivity); sem ela
                  // (preview/teste), NEW_TASK é o que o Android exige.
                  if (activity == null) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                  (activity ?: context).startActivity(chooser)
                }.onFailure { error ->
                  if (error is CancellationException) throw error
                  showFeedback(context.str(R.string.report_share_failed), isError = true)
                }
              }
            }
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
            runCatching {
              val cm = checkNotNull(clipboard) { "ClipboardManager unavailable" }
              cm.setPrimaryClip(ClipData.newPlainText(context.str(R.string.report_title), fullText))
            }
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
            saveDocument = document
            val now = Calendar.getInstance()
            val english = appLocale(context).language == "en"
            runCatching {
              saveLauncher.launch(
                meetingReportPdfFileName(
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
              val doc = document ?: error("sem relatório")
              printManager.print(
                context.str(R.string.report_title),
                ReportPrintAdapter(
                  printContext,
                  context.str(R.string.report_title),
                  doc,
                  texts,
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
 * Prévia da folha do PC na tela: papel branco e tinta escura em
 * qualquer tema (igual ao `@media print`), título, meta, resumo,
 * tabela Parte/Planejado/Real/Diferença/Estado com números à
 * direita e diferença colorida, e checklist Verificação/Detalhe/
 * Estado. É o mesmo documento do PDF/impressão
 * ([MeetingReportDocument]), só desenhado em Compose.
 */
@Composable
private fun ReportPreview(
  document: MeetingReportDocument,
  texts: MeetingReportTexts,
  modifier: Modifier = Modifier,
) {
  val ink = Color(ReportSheetStyle.INK)
  val meta = Color(ReportSheetStyle.META)
  Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(
      document.title,
      color = ink,
      fontSize = 19.sp,
      lineHeight = 24.sp,
      fontWeight = FontWeight.Bold,
    )
    if (document.meta.isNotBlank()) {
      Text(document.meta, color = meta, fontSize = 13.sp, lineHeight = 18.sp)
    }
    Spacer(Modifier.height(6.dp))
    for (line in document.summary) {
      Text(line, color = ink, fontSize = 14.sp, lineHeight = 19.sp)
    }
    Spacer(Modifier.height(8.dp))
    // Cabeçalhos numéricos curtos (Plan./Real/Dif.) sem quebra:
    // os completos do PC ficam no PDF/impressão (bloco 36).
    ReportTableHeader(
      listOf(
        texts.columnPart to 2.2f,
        texts.columnPlannedShort to 0.85f,
        texts.columnActualShort to 0.75f,
        texts.columnDeltaShort to 0.8f,
        texts.columnStatus to 1.15f,
      ),
      numericFrom = 1,
      numericTo = 3,
    )
    for (row in document.rows) {
      Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(row.title, color = ink, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.weight(2.2f))
        Text(row.planned, color = ink, fontSize = 13.sp, textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.weight(0.85f))
        Text(row.actual, color = ink, fontSize = 13.sp, textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.weight(0.75f))
        Text(
          row.delta,
          color = when (row.deltaOver) {
            true -> Color(ReportSheetStyle.OVER)
            false -> Color(ReportSheetStyle.UNDER)
            null -> ink
          },
          fontSize = 13.sp,
          fontWeight = if (row.deltaOver != null) FontWeight.Bold else FontWeight.Normal,
          textAlign = TextAlign.End,
          maxLines = 1,
          modifier = Modifier.weight(0.8f),
        )
        Text(row.statusLabel, color = ink, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.weight(1.15f))
      }
      Box(Modifier.fillMaxWidth().height(0.5.dp).background(Color(ReportSheetStyle.RULE)))
    }
    if (document.checklistRows.isNotEmpty()) {
      Spacer(Modifier.height(14.dp))
      Text(
        document.checklistTitle,
        color = ink,
        fontSize = 16.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Bold,
      )
      if (document.checklistMeta.isNotBlank()) {
        Text(document.checklistMeta, color = meta, fontSize = 13.sp, lineHeight = 18.sp)
      }
      Spacer(Modifier.height(6.dp))
      ReportTableHeader(
        listOf(
          texts.checkColumn to 1.5f,
          texts.detailColumn to 2.4f,
          texts.columnStatus to 1.1f,
        ),
        numericFrom = -1,
        numericTo = -1,
      )
      for (row in document.checklistRows) {
        Row(
          Modifier.fillMaxWidth().padding(vertical = 5.dp),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(row.label, color = ink, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.weight(1.5f))
          Text(row.detail, color = ink, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.weight(2.4f))
          Text(
            row.statusLabel,
            color = when (row.statusKind) {
              "error" -> Color(ReportSheetStyle.OVER)
              "warning" -> Color(ReportSheetStyle.WARNING)
              else -> ink
            },
            fontSize = 13.sp,
            lineHeight = 17.sp,
            fontWeight = if (row.statusKind == "error" || row.statusKind == "warning") {
              FontWeight.Bold
            } else {
              FontWeight.Normal
            },
            modifier = Modifier.weight(1.1f),
          )
        }
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(Color(ReportSheetStyle.RULE)))
      }
    }
  }
}

/** Cabeçalho da tabela da folha: negrito, régua forte embaixo. */
@Composable
private fun ReportTableHeader(
  columns: List<Pair<String, Float>>,
  numericFrom: Int,
  numericTo: Int,
) {
  Column {
    Row(
      Modifier.fillMaxWidth().padding(vertical = 5.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      columns.forEachIndexed { index, (label, weight) ->
        Text(
          label,
          color = Color(ReportSheetStyle.INK),
          fontSize = 12.sp,
          lineHeight = 16.sp,
          fontWeight = FontWeight.Bold,
          textAlign = if (index in numericFrom..numericTo) TextAlign.End else TextAlign.Start,
          // Numérico nunca quebra (cabeçalho curto da prévia).
          maxLines = if (index in numericFrom..numericTo) 1 else Int.MAX_VALUE,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(weight),
        )
      }
    }
    Box(Modifier.fillMaxWidth().height(1.5.dp).background(Color(ReportSheetStyle.INK)))
  }
}
