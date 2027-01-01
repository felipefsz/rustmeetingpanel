package com.example.ui.remote

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.QrCustomItem
import com.example.core.RemoteState
import com.example.core.availableQrResources
import com.example.core.createQrBitmap
import com.example.core.qrActionBody
import com.example.core.qrCustomItemsSettingsBody
import com.example.ui.shell.FloatingBackButton
import com.example.ui.shell.glassBorder
import com.example.ui.str
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.LowerThirdInk
import com.example.ui.theme.LowerThirdSubInk
import com.example.ui.theme.MediaStageBg
import com.example.ui.theme.PanelControl
import com.example.ui.theme.PanelRadius
import com.example.ui.theme.bestOnColor
import com.example.ui.theme.ensureContrast
import com.example.ui.sheetCap

/**
 * Gerenciador de Códigos QR standalone (1:1 com `/painel`):
 * - Alterna entre todos os QRs reconhecidos da semana e links personalizados.
 * - Gera prévia QR nítida preto-sobre-branco via ZXing.
 * - Coloca no ar (`POST /api/action` "qr" com resource no corpo) e
 *   gerencia `settings.qrCustomItems` via `POST /api/settings`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QrManagerSheet(
  s: RemoteState,
  canOperate: Boolean,
  post: Poster,
  onNotice: (String) -> Unit,
  onDismiss: () -> Unit,
  // Item vindo da busca (bloco 39): abre o gerenciador já neste QR
  // (id do item custom ou id da parte do recurso), sem pôr no ar.
  initialQrId: String = "",
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val options = remember(s) { availableQrResources(s) }
  var selectedIndex by remember(options.size, s.overlay.resource.url, initialQrId) {
    val focusIdx =
      if (initialQrId.isBlank()) -1
      else options.indexOfFirst { it.id == initialQrId || it.partId == initialQrId }
    val activeIdx = options.indexOfFirst { it.url == s.overlay.resource.url }
    mutableIntStateOf(
      when {
        focusIdx >= 0 -> focusIdx
        activeIdx >= 0 -> activeIdx
        else -> 0
      }
    )
  }
  val safeIndex = selectedIndex.coerceIn(0, (options.size - 1).coerceAtLeast(0))
  val current = options.getOrNull(safeIndex)
  val qrLive = s.overlay.visible && s.overlay.mode == "qr"
  val currentOnAir = qrLive && current != null && s.overlay.resource.url == current.url
  val qrBmp = remember(current?.url) { current?.let { createQrBitmap(it.url, 420) } }

  var customDialogItem by remember { mutableStateOf<QrCustomItem?>(null) }
  var pendingDelete by remember { mutableStateOf<QrCustomItem?>(null) }
  var isNewCustom by remember { mutableStateOf(false) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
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
        FloatingBackButton(onDismiss, stringResource(R.string.nav_back_cd))
        Column(Modifier.weight(1f)) {
          Text(
            stringResource(R.string.qr_manager_eyebrow),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = ext.tealAccent,
          )
          Text(
            stringResource(R.string.qr_manager_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
          )
        }
        if (qrLive) {
          Seal(stringResource(R.string.seal_on_air), true)
        }
      }

      if (current == null) {
        Card(
          shape = RoundedCornerShape(PanelRadius.card),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = glassBorder(),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            Modifier.fillMaxWidth().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = ext.tealAccent, modifier = Modifier.size(36.dp))
            Text(
              stringResource(R.string.qr_manager_empty),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
            )
          }
        }
      } else {
        Card(
          shape = RoundedCornerShape(PanelRadius.card),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(if (currentOnAir) 2.dp else 1.dp, if (currentOnAir) ext.tealAccent else ext.hairline),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            Modifier.fillMaxWidth().padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            if (options.size > 1) {
              Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                IconButton(
                  onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    selectedIndex = (safeIndex - 1 + options.size) % options.size
                  },
                  modifier = Modifier.testTag("qr_prev_button"),
                ) {
                  Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.qr_prev_cd))
                }
                Text(
                  "${safeIndex + 1} / ${options.size}",
                  style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  textAlign = TextAlign.Center,
                  modifier = Modifier.weight(1f),
                )
                IconButton(
                  onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    selectedIndex = (safeIndex + 1) % options.size
                  },
                  modifier = Modifier.testTag("qr_next_button"),
                ) {
                  Icon(Icons.AutoMirrored.Rounded.ArrowForward, stringResource(R.string.qr_next_cd))
                }
              }
            }
            if (qrBmp != null) {
              Surface(
                color = Color.White,
                shape = RoundedCornerShape(PanelRadius.card),
                border = BorderStroke(1.dp, ext.hairline),
              ) {
                Image(
                  bitmap = qrBmp.asImageBitmap(),
                  contentDescription = current.title,
                  modifier = Modifier.padding(12.dp).size(176.dp).testTag("qr_preview_image"),
                )
              }
            }
            if (current.label.isNotBlank()) {
              Text(
                current.label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = ext.tealAccent,
              )
            }
            Text(
              current.title,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              textAlign = TextAlign.Center,
              color = MaterialTheme.colorScheme.onSurface,
            )
            if (current.subtitle.isNotBlank()) {
              Text(
                current.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
              )
            }
            if (current.caption.isNotBlank()) {
              Text(
                current.caption,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
              )
            }
            Text(
              current.url,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        if (canOperate) {
          val simpleDisplay = s.settings.qrDisplayMode == "simple"
          val btnBg = if (currentOnAir) ext.wine else MaterialTheme.colorScheme.primary
          Button(
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              if (currentOnAir) {
                post("/api/action", sceneBody("hide"), context.str(R.string.notice_hidden))
              } else {
                post(
                  "/api/action",
                  qrActionBody(current, simpleDisplay = simpleDisplay, selectedPartId = s.overlay.selectedPartId),
                  context.str(R.string.notice_qr_on_air),
                )
              }
            },
            colors = ButtonDefaults.buttonColors(
              containerColor = btnBg,
              contentColor = bestOnColor(btnBg),
            ),
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("qr_toggle_air_button"),
          ) {
            Text(
              stringResource(if (currentOnAir) R.string.qr_hide_air else R.string.qr_show_air),
              fontWeight = FontWeight.Bold,
            )
          }
        }
      }

      if (canOperate) {
        Row(
          Modifier.fillMaxWidth().padding(top = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(Modifier.weight(1f)) { SectionTitle(stringResource(R.string.qr_custom_section)) }
          OutlinedButton(
            onClick = {
              isNewCustom = true
              customDialogItem = QrCustomItem(id = "qr-custom-${System.currentTimeMillis()}")
            },
            shape = RoundedCornerShape(PanelRadius.button),
            contentPadding = PaddingValues(horizontal = 12.dp),
            modifier = Modifier.heightIn(min = 48.dp).testTag("qr_custom_add_button"),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.qr_custom_add), maxLines = 1)
          }
        }
        if (s.settings.qrCustomItems.isNotEmpty()) {
          Card(
            shape = RoundedCornerShape(PanelRadius.card),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = glassBorder(),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(Modifier.fillMaxWidth()) {
              s.settings.qrCustomItems.forEachIndexed { idx, item ->
                if (idx > 0) HorizontalDivider(color = ext.hairline)
                Row(
                  Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(Modifier.weight(1f)) {
                    Text(item.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                      item.url,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  IconButton(
                    onClick = {
                      isNewCustom = false
                      customDialogItem = item
                    },
                  ) {
                    Icon(Icons.Rounded.Edit, stringResource(R.string.common_edit), tint = ext.tealAccent)
                  }
                  IconButton(
                    onClick = { pendingDelete = item },
                  ) {
                    Icon(Icons.Rounded.Delete, stringResource(R.string.common_delete), tint = ext.wine)
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  pendingDelete?.let { item ->
    AlertDialog(
      onDismissRequest = { pendingDelete = null },
      title = { Text(stringResource(R.string.common_delete)) },
      text = { Text(item.title) },
      confirmButton = {
        Button(onClick = {
          val updated = s.settings.qrCustomItems.filterNot { it.id == item.id }
          post("/api/settings", qrCustomItemsSettingsBody(updated), context.str(R.string.qr_custom_deleted))
          pendingDelete = null
        }) { Text(stringResource(R.string.common_delete)) }
      },
      dismissButton = {
        OutlinedButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.common_cancel)) }
      },
    )
  }

  customDialogItem?.let { editing ->
    var cTitle by remember(editing.id) { mutableStateOf(editing.title) }
    var cUrl by remember(editing.id) { mutableStateOf(editing.url) }
    var cLabel by remember(editing.id) { mutableStateOf(editing.label) }
    var cSubtitle by remember(editing.id) { mutableStateOf(editing.subtitle) }
    var cCaption by remember(editing.id) { mutableStateOf(editing.caption) }
    var cError by remember { mutableStateOf(false) }
    val simpleDisplay = s.settings.qrDisplayMode == "simple"
    val previewBmp = remember(cUrl) {
      val trimmed = cUrl.trim()
      if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
        createQrBitmap(trimmed, 320)
      } else null
    }

    ModalBottomSheet(
      onDismissRequest = { customDialogItem = null },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
      Column(
        Modifier
          .fillMaxWidth()
          .sheetCap()
          .imePadding()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp)
          .padding(bottom = 24.dp)
          .testTag("qr_custom_sheet"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          FloatingBackButton({ customDialogItem = null }, stringResource(R.string.nav_back_cd))
          Column(Modifier.weight(1f)) {
            Text(
              stringResource(R.string.qr_manager_eyebrow),
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              color = ext.tealAccent,
            )
            Text(
              stringResource(if (isNewCustom) R.string.qr_custom_add else R.string.qr_custom_edit),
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
            modifier = Modifier.fillMaxWidth().testTag("qr_custom_preview"),
          ) {
            Box(Modifier.fillMaxWidth().padding(14.dp), contentAlignment = Alignment.Center) {
              Surface(
                color = Color.White,
                shape = RoundedCornerShape(PanelRadius.card),
                shadowElevation = 3.dp,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(
                  Modifier.fillMaxWidth().padding(14.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  if (previewBmp != null) {
                    Image(
                      bitmap = previewBmp.asImageBitmap(),
                      contentDescription = cTitle.ifBlank { context.str(R.string.qr_preview_title_fallback) },
                      modifier = Modifier.size(136.dp),
                    )
                  } else {
                    Column(
                      horizontalAlignment = Alignment.CenterHorizontally,
                      verticalArrangement = Arrangement.spacedBy(4.dp),
                      modifier = Modifier.padding(vertical = 12.dp),
                    ) {
                      Icon(
                        Icons.Rounded.QrCode2,
                        contentDescription = null,
                        tint = LowerThirdSubInk,
                        modifier = Modifier.size(44.dp),
                      )
                      Text(
                        stringResource(R.string.qr_preview_url_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = LowerThirdSubInk,
                        textAlign = TextAlign.Center,
                      )
                    }
                  }
                  if (!simpleDisplay && cLabel.isNotBlank()) {
                    Text(
                      cLabel.trim().uppercase(),
                      style = MaterialTheme.typography.labelSmall,
                      fontWeight = FontWeight.Bold,
                      color = ensureContrast(ext.monthAccent, Color.White, 4.5f),
                    )
                  }
                  Text(
                    cTitle.trim().ifBlank { context.str(R.string.qr_preview_title_fallback) },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = LowerThirdInk,
                    textAlign = TextAlign.Center,
                  )
                  if (!simpleDisplay && cSubtitle.isNotBlank()) {
                    Text(
                      cSubtitle.trim(),
                      style = MaterialTheme.typography.bodySmall,
                      color = LowerThirdSubInk,
                      textAlign = TextAlign.Center,
                    )
                  }
                  if (cCaption.isNotBlank()) {
                    Text(
                      cCaption.trim(),
                      style = MaterialTheme.typography.labelMedium,
                      color = LowerThirdSubInk,
                      textAlign = TextAlign.Center,
                    )
                  }
                }
              }
            }
          }
        }

        OutlinedTextField(
          value = cTitle,
          onValueChange = { cTitle = it; cError = false },
          label = { Text(stringResource(R.string.part_qr_title)) },
          singleLine = true,
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.fillMaxWidth().testTag("qr_custom_title_field"),
        )
        OutlinedTextField(
          value = cUrl,
          onValueChange = { cUrl = it; cError = false },
          label = { Text(stringResource(R.string.part_qr_url)) },
          singleLine = true,
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.fillMaxWidth().testTag("qr_custom_url_field"),
        )
        OutlinedTextField(
          value = cLabel,
          onValueChange = { cLabel = it },
          label = { Text(stringResource(R.string.qr_custom_label_field)) },
          singleLine = true,
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = cSubtitle,
          onValueChange = { cSubtitle = it },
          label = { Text(stringResource(R.string.part_qr_subtitle)) },
          singleLine = true,
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = cCaption,
          onValueChange = { cCaption = it },
          label = { Text(stringResource(R.string.part_qr_caption)) },
          singleLine = true,
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.fillMaxWidth(),
        )
        if (cError) {
          Text(
            stringResource(R.string.qr_custom_invalid),
            color = ext.wine,
            style = MaterialTheme.typography.bodySmall,
          )
        }
        Button(
          onClick = {
            val u = cUrl.trim()
            if (cTitle.isBlank() || !(u.startsWith("http://", true) || u.startsWith("https://", true))) {
              cError = true
              return@Button
            }
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            val next = QrCustomItem(
              id = editing.id,
              label = cLabel.trim(),
              title = cTitle.trim(),
              subtitle = cSubtitle.trim(),
              url = u,
              caption = cCaption.trim(),
            )
            val updated =
              if (isNewCustom) s.settings.qrCustomItems + next
              else s.settings.qrCustomItems.map { if (it.id == next.id) next else it }
            customDialogItem = null
            post("/api/settings", qrCustomItemsSettingsBody(updated), context.str(R.string.qr_custom_saved))
          },
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.fillMaxWidth().heightIn(min = PanelControl.fieldBoxHeight).testTag("qr_custom_save_button"),
        ) { Text(stringResource(R.string.common_save), fontWeight = FontWeight.Bold) }
      }
    }
  }
}
