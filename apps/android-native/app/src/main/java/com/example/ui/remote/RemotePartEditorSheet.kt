package com.example.ui.remote

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.RemotePart
import com.example.core.RemotePartDisplay
import com.example.core.createQrBitmap
import com.example.core.partProgramAddBody
import com.example.core.partProgramDeleteBody
import com.example.core.partProgramUpdateBody
import com.example.ui.OperatePoster
import com.example.ui.shell.FloatingBackButton
import com.example.ui.shell.glassBorder
import com.example.ui.str
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.LowerThirdInk
import com.example.ui.theme.LowerThirdSubInk
import com.example.ui.theme.MediaStageBg
import com.example.ui.theme.OnOverlayLight
import com.example.ui.theme.PanelControl
import com.example.ui.theme.PanelRadius
import com.example.ui.theme.TealAccentDark
import com.example.ui.userMessage
import com.example.ui.sheetCap
import kotlinx.coroutines.launch

/**
 * Editor completo de partes da reunião (`POST /api/program` add/update/delete):
 * permite criar/editar título, seção, duração, detalhe, imagem, flags de exibição,
 * campos do estudo/publicação e QR dedicado da parte.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PartEditorSheet(
  part: RemotePart?,
  qrManual: Boolean = false,
  canOperate: Boolean,
  operatePost: OperatePoster,
  onSaved: (String) -> Unit,
  onDeleted: () -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val scope = rememberCoroutineScope()
  val isNew = part == null

  var section by remember(part?.id) {
    mutableStateOf(part?.section?.ifBlank { context.str(R.string.parts_program_fallback) }
      ?: context.str(R.string.parts_program_fallback))
  }
  var title by remember(part?.id) { mutableStateOf(part?.title.orEmpty()) }
  var duration by remember(part?.id) { mutableStateOf(part?.durationLabel.orEmpty()) }
  var detail by remember(part?.id) { mutableStateOf(part?.detail.orEmpty()) }
  var imageUrl by remember(part?.id) {
    mutableStateOf(part?.imageSourceUrl?.ifBlank { part.imagePath }.orEmpty())
  }
  var showTitle by remember(part?.id) { mutableStateOf(part?.display?.title ?: true) }
  var showDuration by remember(part?.id) { mutableStateOf(part?.display?.duration ?: true) }
  var showDetail by remember(part?.id) { mutableStateOf(part?.display?.detail ?: true) }
  var showImage by remember(part?.id) { mutableStateOf(part?.display?.image ?: true) }
  var showStudy by remember(part?.id) { mutableStateOf(part?.display?.study ?: true) }
  var showQr by remember(part?.id) { mutableStateOf((part?.display?.qr ?: false) || qrManual) }

  var studyBook by remember(part?.id) { mutableStateOf(part?.study?.book.orEmpty()) }
  var studyContext by remember(part?.id) { mutableStateOf(part?.study?.chapter.orEmpty()) }
  var studyTitle by remember(part?.id) { mutableStateOf(part?.study?.title.orEmpty()) }

  var qrTitle by remember(part?.id) { mutableStateOf(part?.resourceTitle.orEmpty()) }
  var qrUrl by remember(part?.id) { mutableStateOf(part?.resourceUrl.orEmpty()) }
  var qrSubtitle by remember(part?.id) { mutableStateOf(part?.resourceSubtitle.orEmpty()) }
  var qrCaption by remember(part?.id) { mutableStateOf(part?.resourceCaption.orEmpty()) }

  var error by remember { mutableStateOf<String?>(null) }
  var busy by remember { mutableStateOf(false) }
  var confirmDelete by remember { mutableStateOf(false) }

  val qrBitmap = remember(qrUrl) {
    val trimmed = qrUrl.trim()
    if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
      createQrBitmap(trimmed, 360)
    } else null
  }

  ModalBottomSheet(
    onDismissRequest = { if (!busy) onDismiss() },
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
  ) {
    Column(
      Modifier
        .fillMaxWidth()
        .sheetCap()
        .imePadding()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp)
        .padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        FloatingBackButton({ if (!busy) onDismiss() }, stringResource(R.string.nav_back_cd))
        Column(Modifier.weight(1f)) {
          Text(
            context.str(R.string.parts_program_fallback).uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = ext.tealAccent,
          )
          Text(
            stringResource(if (isNew) R.string.part_new_title else R.string.part_edit_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
          )
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          stringResource(R.string.live_preview_eyebrow),
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.Bold,
          color = ext.tealAccent,
        )
        Surface(
          shape = RoundedCornerShape(PanelRadius.card),
          color = MediaStageBg,
          border = glassBorder(onDark = true),
          modifier = Modifier.fillMaxWidth().testTag("part_editor_preview"),
        ) {
          Column(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(3.dp).background(TealAccentDark))
            Column(
              Modifier.fillMaxWidth().padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                section.trim().ifBlank { context.str(R.string.parts_program_fallback) }.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = TealAccentDark,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                if (showTitle) {
                  Text(
                    title.trim().ifBlank { context.str(R.string.part_title_field) },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = OnOverlayLight,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                  )
                } else {
                  Text(
                    stringResource(R.string.part_preview_title_hidden),
                    style = MaterialTheme.typography.bodySmall,
                    color = OnOverlayLight.copy(alpha = 0.55f),
                    modifier = Modifier.weight(1f),
                  )
                }
                if (showDuration && duration.isNotBlank()) {
                  Surface(
                    shape = RoundedCornerShape(PanelRadius.pill),
                    color = OnOverlayLight.copy(alpha = 0.14f),
                  ) {
                    Text(
                      duration.trim(),
                      color = OnOverlayLight,
                      style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                      fontWeight = FontWeight.Bold,
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                  }
                }
              }
              if (showDetail && detail.isNotBlank()) {
                Text(
                  detail.trim(),
                  style = MaterialTheme.typography.bodySmall,
                  color = OnOverlayLight.copy(alpha = 0.85f),
                  maxLines = 3,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              if (showImage && imageUrl.isNotBlank()) {
                Surface(
                  shape = RoundedCornerShape(PanelRadius.button),
                  color = OnOverlayLight.copy(alpha = 0.10f),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Row(
                    Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Icon(Icons.Rounded.Image, null, tint = TealAccentDark, modifier = Modifier.size(16.dp))
                    Text(
                      "${stringResource(R.string.part_preview_image_badge)}: ${imageUrl.trim()}",
                      color = OnOverlayLight,
                      style = MaterialTheme.typography.labelSmall,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
              }
              val studySummary = listOf(studyBook, studyContext, studyTitle)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString(" · ")
              if (showStudy && studySummary.isNotEmpty()) {
                Surface(
                  shape = RoundedCornerShape(PanelRadius.button),
                  color = OnOverlayLight.copy(alpha = 0.10f),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(
                    studySummary,
                    color = OnOverlayLight,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                  )
                }
              }
              if (showQr && (qrBitmap != null || qrTitle.isNotBlank() || qrUrl.isNotBlank())) {
                Surface(
                  shape = RoundedCornerShape(PanelRadius.button),
                  color = Color.White,
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Row(
                    Modifier.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                  ) {
                    if (qrBitmap != null) {
                      Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = qrTitle.ifBlank { title },
                        modifier = Modifier.size(52.dp),
                      )
                    } else {
                      Icon(
                        Icons.Rounded.QrCode2,
                        contentDescription = null,
                        tint = LowerThirdInk,
                        modifier = Modifier.size(36.dp),
                      )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                      Text(
                        qrTitle.trim().ifBlank { context.str(R.string.qr_preview_title_fallback) },
                        color = LowerThirdInk,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      val qrMeta = qrSubtitle.trim().ifBlank { qrCaption.trim() }.ifBlank { qrUrl.trim() }
                      if (qrMeta.isNotEmpty()) {
                        Text(
                          qrMeta,
                          color = LowerThirdSubInk,
                          style = MaterialTheme.typography.bodySmall,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }

      OutlinedTextField(
        value = section,
        onValueChange = { section = it; error = null },
        label = { Text(stringResource(R.string.part_section_field)) },
        singleLine = true,
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().testTag("part_editor_section"),
      )
      OutlinedTextField(
        value = title,
        onValueChange = { title = it; error = null },
        label = { Text(stringResource(R.string.part_title_field)) },
        singleLine = true,
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().testTag("part_editor_title"),
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = duration,
          onValueChange = { duration = it },
          label = { Text(stringResource(R.string.part_duration_field)) },
          singleLine = true,
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.weight(1f).testTag("part_editor_duration"),
        )
      }
      OutlinedTextField(
        value = detail,
        onValueChange = { detail = it },
        label = { Text(stringResource(R.string.part_detail_field)) },
        minLines = 2,
        maxLines = 4,
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().testTag("part_editor_detail"),
      )
      OutlinedTextField(
        value = imageUrl,
        onValueChange = { imageUrl = it },
        label = { Text(stringResource(R.string.part_image_url_field)) },
        singleLine = true,
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().testTag("part_editor_image_url"),
      )

      SectionTitle(stringResource(R.string.part_display_section))
      Surface(
        shape = RoundedCornerShape(PanelRadius.card),
        color = MaterialTheme.colorScheme.surface,
        border = glassBorder(),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
          MergedSwitchRow(
            title = stringResource(R.string.part_display_title),
            body = "",
            checked = showTitle,
            onCheckedChange = { showTitle = it },
            testTag = "part_editor_show_title",
          )
          HorizontalDivider(color = ext.hairline)
          MergedSwitchRow(
            title = stringResource(R.string.part_display_duration),
            body = "",
            checked = showDuration,
            onCheckedChange = { showDuration = it },
            testTag = "part_editor_show_duration",
          )
          HorizontalDivider(color = ext.hairline)
          MergedSwitchRow(
            title = stringResource(R.string.part_display_detail),
            body = "",
            checked = showDetail,
            onCheckedChange = { showDetail = it },
            testTag = "part_editor_show_detail",
          )
          HorizontalDivider(color = ext.hairline)
          MergedSwitchRow(
            title = stringResource(R.string.part_toggle_image),
            body = "",
            checked = showImage,
            onCheckedChange = { showImage = it },
            testTag = "part_editor_show_image",
          )
          HorizontalDivider(color = ext.hairline)
          MergedSwitchRow(
            title = stringResource(R.string.part_toggle_study),
            body = "",
            checked = showStudy,
            onCheckedChange = { showStudy = it },
            testTag = "part_editor_show_study",
          )
          HorizontalDivider(color = ext.hairline)
          MergedSwitchRow(
            title = stringResource(R.string.part_toggle_qr),
            body = "",
            checked = showQr,
            onCheckedChange = { showQr = it },
            testTag = "part_editor_show_qr",
          )
        }
      }

      SectionTitle(stringResource(R.string.part_study_section))
      OutlinedTextField(
        value = studyBook,
        onValueChange = { studyBook = it },
        label = { Text(stringResource(R.string.part_study_book)) },
        singleLine = true,
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().testTag("part_editor_study_book"),
      )
      OutlinedTextField(
        value = studyContext,
        onValueChange = { studyContext = it },
        label = { Text(stringResource(R.string.part_study_context)) },
        singleLine = true,
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().testTag("part_editor_study_context"),
      )
      OutlinedTextField(
        value = studyTitle,
        onValueChange = { studyTitle = it },
        label = { Text(stringResource(R.string.part_study_topic)) },
        singleLine = true,
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().testTag("part_editor_study_title"),
      )

      SectionTitle(stringResource(R.string.part_qr_section))
      OutlinedTextField(
        value = qrTitle,
        onValueChange = { qrTitle = it },
        label = { Text(stringResource(R.string.part_qr_title)) },
        singleLine = true,
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().testTag("part_editor_qr_title"),
      )
      OutlinedTextField(
        value = qrUrl,
        onValueChange = { qrUrl = it; error = null },
        label = { Text(stringResource(R.string.part_qr_url)) },
        singleLine = true,
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().testTag("part_editor_qr_url"),
      )
      OutlinedTextField(
        value = qrSubtitle,
        onValueChange = { qrSubtitle = it },
        label = { Text(stringResource(R.string.part_qr_subtitle)) },
        singleLine = true,
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth(),
      )
      OutlinedTextField(
        value = qrCaption,
        onValueChange = { qrCaption = it },
        label = { Text(stringResource(R.string.part_qr_caption)) },
        singleLine = true,
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth(),
      )
      if (qrBitmap != null) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
          Surface(
            color = Color.White,
            shape = RoundedCornerShape(PanelRadius.card),
            border = BorderStroke(1.dp, ext.hairline),
          ) {
            Image(
              bitmap = qrBitmap.asImageBitmap(),
              contentDescription = qrTitle.ifBlank { title },
              modifier = Modifier.padding(10.dp).size(132.dp),
            )
          }
        }
      }

      if (error != null) {
        Text(error!!, color = ext.wine, style = MaterialTheme.typography.bodySmall)
      }

      Button(
        onClick = {
          if (title.isBlank()) {
            error = context.str(R.string.part_need_title)
            return@Button
          }
          val trimmedQr = qrUrl.trim()
          if (trimmedQr.isNotEmpty() &&
            !trimmedQr.startsWith("http://", true) &&
            !trimmedQr.startsWith("https://", true)
          ) {
            error = context.str(R.string.part_need_qr_url)
            return@Button
          }
          busy = true
          haptics.performHapticFeedback(HapticFeedbackType.LongPress)
          val display = RemotePartDisplay(
            title = showTitle,
            duration = showDuration,
            detail = showDetail,
            image = showImage,
            qr = showQr,
            study = showStudy,
          )
          val body =
            if (isNew) {
              partProgramAddBody(
                section = section,
                title = title,
                duration = duration,
                detail = detail,
                imageUrl = imageUrl,
                display = display,
                studyBook = studyBook,
                studyContext = studyContext,
                studyTitle = studyTitle,
                qrTitle = qrTitle,
                qrUrl = qrUrl,
                qrSubtitle = qrSubtitle,
                qrCaption = qrCaption,
              )
            } else {
              partProgramUpdateBody(
                id = part!!.id,
                section = section,
                title = title,
                duration = duration,
                detail = detail,
                imageUrl = imageUrl,
                display = display,
                studyBook = studyBook,
                studyContext = studyContext,
                studyTitle = studyTitle,
                qrTitle = qrTitle,
                qrUrl = qrUrl,
                qrSubtitle = qrSubtitle,
                qrCaption = qrCaption,
                qrCustom = part.resourceCustom || trimmedQr.isNotEmpty(),
              )
            }
          scope.launch {
            operatePost("/api/program", body, 10_000)
              .onSuccess {
                busy = false
                onSaved(title.trim())
                onDismiss()
              }
              .onFailure {
                busy = false
                error = it.userMessage(context, R.string.err_connection_failed)
              }
          }
        },
        enabled = canOperate && !busy,
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().heightIn(min = PanelControl.fieldBoxHeight).testTag("part_editor_save_button"),
      ) {
        Text(stringResource(R.string.part_save), fontWeight = FontWeight.Bold)
      }

      if (!isNew && canOperate) {
        OutlinedButton(
          onClick = { confirmDelete = true },
          enabled = !busy,
          shape = RoundedCornerShape(PanelRadius.button),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = ext.wine),
          modifier = Modifier.fillMaxWidth().heightIn(min = PanelControl.fieldBoxHeight).testTag("part_editor_delete_button"),
        ) { Text(stringResource(R.string.common_delete)) }
      }
    }
  }

  if (confirmDelete && part != null) {
    AlertDialog(
      onDismissRequest = { confirmDelete = false },
      title = { Text(stringResource(R.string.common_delete)) },
      text = { Text(stringResource(R.string.part_delete_confirm)) },
      confirmButton = {
        TextButton(
          onClick = {
            confirmDelete = false
            busy = true
            scope.launch {
              operatePost("/api/program", partProgramDeleteBody(part.id), 10_000)
                .onSuccess {
                  busy = false
                  onDeleted()
                  onDismiss()
                }
                .onFailure {
                  busy = false
                  error = it.userMessage(context, R.string.err_connection_failed)
                }
            }
          },
        ) { Text(stringResource(R.string.common_delete), color = ext.wine) }
      },
      dismissButton = {
        TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.common_cancel)) }
      },
    )
  }
}
