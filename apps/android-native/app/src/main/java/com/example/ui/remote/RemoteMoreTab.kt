package com.example.ui.remote

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.RemoteProfile
import com.example.core.RemoteSession
import com.example.core.RemoteState
import com.example.core.meetingIsWeekend
import com.example.core.meetingTypeBody
import com.example.network.RemoteApi
import com.example.ui.OpeningSongRow
import com.example.ui.LegalSheet
import com.example.ui.LocalizedSheetContent
import com.example.ui.SheetHeaderRow
import com.example.ui.TutorialSheet
import com.example.ui.shell.PanelSegmentedControl
import com.example.ui.shell.glassBorder
import com.example.ui.str
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.PanelRadius
import com.example.ui.sheetCap
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Aba Mais — redesign bloco 29 (organização de app grande de configurações):
 * 1. Hero da sessão (PC + reunião + papel/perfil em pílulas), sem lista solta.
 * 2. Configurações como linha de navegação destacada (chip de ícone + chevron).
 * 3. Reunião agrupada num card só: semana/data + tipo (+ cântico inicial).
 * 4. Grade 2×2 de atalhos com chip tingido e estado: Lower, QR, Checklist, Ajuda.
 * 5. Congregação: avatar com inicial, ativa destacada, "Trocar" em pílula.
 * 6. Ações de PC agrupadas num card (ler QR / trocar de PC).
 * Funções, rotas e testTags idênticos aos de antes; paleta intocada.
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun MoreTab(
  s: RemoteState,
  session: RemoteSession?,
  host: String,
  onChangePc: () -> Unit,
  onScanNewQr: () -> Unit,
  post: Poster,
  onNotice: (String) -> Unit,
  onOpenWeek: () -> Unit,
  onOpenSong: () -> Unit,
  onOpenSettings: () -> Unit = {},
  onOpenLowerSheet: () -> Unit = {},
  onOpenQrManager: () -> Unit = {},
  bottomPadding: Dp = 16.dp,
  topPadding: Dp = 8.dp,
  isPreview: Boolean = false,
  canOperate: Boolean = false,
  // Histórico/relatório moram no orquestrador (busca e atalho do
  // ícone abrem as mesmas folhas); null = estado local (testes).
  onOpenHistory: (() -> Unit)? = null,
  onOpenReport: (() -> Unit)? = null,
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val canOperate = session?.canOperate == true
  var showTutorial by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
  var showReport by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
  var showHistory by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
  var showLegal by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

  LazyColumn(
    Modifier.fillMaxSize().padding(horizontal = 16.dp),
    contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    // 1) Hero da sessão -----------------------------------------------------
    item(key = "hero", contentType = "hero") {
      MoreGroupCard(accent = ext.tealAccent) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            MoreIconChip(Icons.Rounded.Computer, ext.tealAccent, size = 52.dp, iconSize = 27.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                context.str(R.string.more_session_section).uppercase(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = ext.tealAccent,
              )
              Text(
                host.ifBlank { "—" },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              s.meeting?.label?.takeIf { it.isNotBlank() }?.let { label ->
                Text(
                  label,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
          @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
          androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            MorePill(
              icon = if (canOperate) Icons.Rounded.CheckCircle else Icons.Rounded.Person,
              text =
                when {
                  canOperate -> context.str(R.string.seal_operate)
                  session != null -> context.str(R.string.seal_view_only)
                  else -> "—"
                },
              tint = if (canOperate) ext.tealAccent else ext.ministry,
            )
            s.activeProfile?.name?.takeIf { it.isNotBlank() }?.let { profile ->
              MorePill(icon = Icons.Rounded.Groups, text = profile, tint = ext.wine)
            }
          }
        }
      }
    }

    // 2) Configurações (linha destacada) ------------------------------------
    item(key = "settings", contentType = "settings") {
      MoreGroupCard(accent = null) {
        MoreNavRow(
          icon = Icons.Rounded.Settings,
          tint = ext.tealAccent,
          title = context.str(R.string.more_open_settings),
          subtitle = context.str(R.string.more_appearance_section),
          testTag = "more_open_settings_button",
          onClick = onOpenSettings,
        )
      }
    }

    // 3) Reunião ------------------------------------------------------------
    item(key = "meeting_title", contentType = "header") {
      MoreSectionHeader(
        Icons.Rounded.CalendarMonth,
        ext.treasures,
        context.str(R.string.more_meeting_section),
      )
    }
    item(key = "meeting", contentType = "meeting") {
      val modeOptions = listOf(
        "auto" to R.string.meeting_type_auto,
        "midweek" to R.string.meeting_type_midweek,
        "weekend" to R.string.meeting_type_weekend,
      )
      MoreGroupCard(accent = ext.treasures) {
        Column {
          MoreNavRow(
            icon = Icons.Rounded.CalendarMonth,
            tint = ext.treasures,
            title = context.str(R.string.more_choose_week_date),
            subtitle = s.meeting?.label.orEmpty(),
            testTag = "more_week_button",
            onClick = onOpenWeek,
          )
          HorizontalDivider(
            modifier = Modifier.padding(start = 70.dp, end = 16.dp),
            color = ext.hairline,
          )
          Column(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              context.str(R.string.meeting_type_label),
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
            )
            PanelSegmentedControl(
              labels = modeOptions.map { stringResource(it.second) },
              selectedIndex = modeOptions.indexOfFirst { it.first == s.settings.meetingMode }.coerceAtLeast(0),
              onSelect = { idx ->
                val mode = modeOptions[idx].first
                post("/api/meeting-type", meetingTypeBody(mode), context.str(modeOptions[idx].second))
              },
              itemTestTags = listOf("more_meeting_mode_auto", "more_meeting_mode_midweek", "more_meeting_mode_weekend"),
              enabled = canOperate,
            )
          }
        }
      }
    }
    if (meetingIsWeekend(s)) {
      item(key = "song", contentType = "song") { OpeningSongRow(s, onOpenSong) }
    }

    // 4) Grade 2×2 de atalhos ----------------------------------------------
    item(key = "tiles_top", contentType = "tiles") {
      Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        MoreTile(
          icon = Icons.Rounded.Badge,
          tint = ext.tealAccent,
          title = context.str(R.string.lt_open_shortcut),
          subtitle = "${s.overlay.speakers.count { it.name.isNotBlank() }}/${s.settings.speakerSlotCount.coerceAtLeast(1)}",
          testTag = "more_lower_shortcut",
          onClick = onOpenLowerSheet,
          modifier = Modifier.weight(1f).fillMaxHeight(),
        )
        val qrOnAir = s.overlay.mode == "qr" && s.overlay.visible
        MoreTile(
          icon = Icons.Rounded.QrCode2,
          tint = ext.ministry,
          title = context.str(R.string.qr_manager_title),
          subtitle = if (qrOnAir) context.str(R.string.seal_on_air) else context.str(R.string.qr_show_air),
          subtitleTint = if (qrOnAir) ext.tealAccent else null,
          testTag = "more_qr_shortcut",
          onClick = onOpenQrManager,
          modifier = Modifier.weight(1f).fillMaxHeight(),
        )
      }
    }
    item(key = "tiles_bottom", contentType = "tiles") {
      Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        PreflightTile(host = host, modifier = Modifier.weight(1f).fillMaxHeight())
        MoreTile(
          icon = Icons.AutoMirrored.Rounded.HelpOutline,
          tint = ext.wine,
          title = context.str(R.string.tutorial_open),
          subtitle = context.str(R.string.tutorial_subtitle),
          testTag = "more_tutorial_button",
          onClick = { showTutorial = true },
          modifier = Modifier.weight(1f).fillMaxHeight(),
        )
      }
      if (showTutorial) TutorialSheet(onDismiss = { showTutorial = false })
    }
    // Relatório da reunião (paridade PC): gerar/prévia/compartilhar/
    // copiar/salvar/imprimir — leitura, vale também só-ver.
    item(key = "report", contentType = "report") {
      MoreGroupCard(accent = ext.tealAccent) {
        MoreNavRow(
          icon = Icons.Rounded.Assessment,
          tint = ext.tealAccent,
          title = context.str(R.string.report_title),
          subtitle = context.str(R.string.report_subtitle),
          testTag = "more_report_button",
          onClick = { if (onOpenReport != null) onOpenReport() else showReport = true },
        )
      }
      if (showReport) {
        MeetingReportSheet(
          s = s,
          host = host,
          onDismiss = { showReport = false },
        )
      }
    }

    // Histórico e ritmo (bloco 38): leitura do PC (view só perfil
    // ativo, operate todos) + cópia local offline; exportar
    // texto/PDF/CSV. Excluir/limpar no PC segue só no PC.
    item(key = "history", contentType = "history") {
      MoreGroupCard(accent = ext.treasures) {
        MoreNavRow(
          icon = Icons.Rounded.History,
          tint = ext.treasures,
          title = context.str(R.string.history_title),
          subtitle = context.str(R.string.history_subtitle),
          testTag = "more_history_button",
          onClick = { if (onOpenHistory != null) onOpenHistory() else showHistory = true },
        )
      }
      if (showHistory) {
        MeetingHistorySheet(
          s = s,
          host = host,
          onDismiss = { showHistory = false },
          isPreview = isPreview,
          canOperate = canOperate,
        )
      }
    }

    // Sobre e licenças (bloco 34): termos, privacidade e licenças —
    // leitura a qualquer momento, também só-ver.
    item(key = "legal", contentType = "legal") {
      MoreGroupCard(accent = ext.ministry) {
        MoreNavRow(
          icon = Icons.AutoMirrored.Rounded.HelpOutline,
          tint = ext.ministry,
          title = context.str(R.string.legal_about_title),
          subtitle = context.str(R.string.legal_about_subtitle),
          testTag = "more_legal_button",
          onClick = { showLegal = true },
        )
      }
      if (showLegal) LegalSheet(onDismiss = { showLegal = false })
    }

    // 5) Congregação ---------------------------------------------------------
    item(key = "congregation_title", contentType = "header") {
      MoreSectionHeader(
        Icons.Rounded.Groups,
        ext.wine,
        context.str(R.string.more_congregation_section),
      )
    }
    item(key = "congregation", contentType = "congregation") {
      var confirmSwitch by remember { mutableStateOf<RemoteProfile?>(null) }
      MoreGroupCard(accent = ext.wine) {
        Column(Modifier.padding(vertical = 4.dp)) {
          if (s.profiles.isEmpty()) {
            Text(
              context.str(R.string.more_no_congregation),
              Modifier.padding(16.dp),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          s.profiles.forEachIndexed { idx, profile ->
            if (idx > 0) {
              HorizontalDivider(
                color = ext.hairline.copy(alpha = 0.65f),
                modifier = Modifier.padding(start = 70.dp, end = 16.dp),
              )
            }
            val active = profile.id == s.activeProfileId
            val displayName = profile.congregationName.ifBlank { profile.name }
            Row(
              Modifier.fillMaxWidth().heightIn(min = 64.dp)
                .background(if (active) ext.tealAccent.copy(alpha = 0.09f) else Color.Transparent)
                .combinedClickable(enabled = canOperate && !active) {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  if (s.overlay.visible || mediaOnAir(s)) confirmSwitch = profile
                  else post(
                    "/api/profiles/switch",
                    JSONObject().put("id", profile.id),
                    context.str(R.string.more_congregation_notice, displayName),
                  )
                }
                .padding(horizontal = 16.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Box(
                Modifier.size(42.dp).clip(CircleShape)
                  .background(hexColor(profile.color, ext.tealAccent)),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  displayName.trim().firstOrNull()?.uppercase() ?: "?",
                  color = Color.White,
                  fontWeight = FontWeight.Bold,
                  style = MaterialTheme.typography.titleMedium,
                )
              }
              Column(Modifier.weight(1f)) {
                Text(
                  displayName,
                  fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                if (profile.name.isNotBlank() && profile.name != profile.congregationName) {
                  Text(
                    profile.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
              when {
                active -> MorePill(
                  icon = Icons.Rounded.Check,
                  text = context.str(R.string.more_active),
                  tint = ext.tealAccent,
                )
                canOperate -> Surface(
                  shape = RoundedCornerShape(PanelRadius.pill),
                  color = Color.Transparent,
                  border = androidx.compose.foundation.BorderStroke(1.dp, ext.tealAccent.copy(alpha = 0.55f)),
                ) {
                  Text(
                    context.str(R.string.more_switch),
                    Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    color = ext.tealAccent,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.labelLarge,
                  )
                }
              }
            }
          }
          if (session != null && !session.canOperate) {
            Text(
              context.str(R.string.more_congregation_view_only),
              Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
      confirmSwitch?.let { profile ->
        AlertDialog(
          onDismissRequest = { confirmSwitch = null },
          title = { LocalizedSheetContent(context) { Text(context.str(R.string.more_switch_congregation_q)) } },
          text = {
            LocalizedSheetContent(context) {
            Text(
              context.str(
                R.string.more_switch_congregation_body,
                profile.congregationName.ifBlank { profile.name },
              )
            )
            }
          },
          confirmButton = {
            LocalizedSheetContent(context) {
            TextButton(
              onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                post(
                  "/api/profiles/switch",
                  JSONObject().putAll("id" to profile.id, "confirmLive" to true),
                  context.str(R.string.more_congregation_notice, profile.congregationName.ifBlank { profile.name }),
                )
                confirmSwitch = null
              }
            ) { Text(context.str(R.string.more_switch)) }
            }
          },
          dismissButton = {
            LocalizedSheetContent(context) {
            TextButton(onClick = { confirmSwitch = null }) { Text(context.str(R.string.common_cancel)) }
            }
          },
        )
      }
    }

    // 6) PC: ações agrupadas -------------------------------------------------
    item(key = "pc_title", contentType = "header") {
      MoreSectionHeader(
        Icons.Rounded.Computer,
        ext.ministry,
        context.str(R.string.more_pc, host).substringBefore(":").trim(),
      )
    }
    item(key = "pc_actions", contentType = "pc") {
      MoreGroupCard(accent = ext.ministry) {
        Column {
          MoreNavRow(
            icon = Icons.Rounded.QrCodeScanner,
            tint = ext.ministry,
            title = context.str(R.string.more_scan_other_pc),
            subtitle = "",
            testTag = "more_scan_qr_button",
            onClick = onScanNewQr,
          )
          HorizontalDivider(
            modifier = Modifier.padding(start = 70.dp, end = 16.dp),
            color = ext.hairline,
          )
          MoreNavRow(
            icon = Icons.Rounded.SwapHoriz,
            tint = ext.wine,
            title = context.str(R.string.more_switch_pc),
            subtitle = host,
            testTag = "more_switch_pc_button",
            onClick = onChangePc,
          )
        }
      }
    }
  }
}

// ---------------------------------------------------------------------------
// Peças do redesign (só desta guia): chip de ícone, card de grupo com régua,
// cabeçalho de seção, linha de navegação, tile da grade e pílula de estado.
// ---------------------------------------------------------------------------

@Composable
private fun MoreIconChip(icon: ImageVector, tint: Color, size: Dp = 40.dp, iconSize: Dp = 21.dp) {
  Box(
    Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.13f)),
    contentAlignment = Alignment.Center,
  ) {
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(iconSize))
  }
}

@Composable
private fun MoreGroupCard(accent: Color?, content: @Composable () -> Unit) {
  Card(
    shape = RoundedCornerShape(PanelRadius.card),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = glassBorder(),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(Modifier.clip(RoundedCornerShape(PanelRadius.card))) {
      if (accent != null) {
        Box(Modifier.fillMaxWidth().height(3.dp).background(accent))
      }
      content()
    }
  }
}

@Composable
private fun MoreSectionHeader(icon: ImageVector, tint: Color, title: String) {
  Row(
    Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 0.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    MoreIconChip(icon, tint, size = 30.dp, iconSize = 17.dp)
    Text(
      title,
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.Bold,
      modifier = Modifier.semantics { heading() },
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun MoreNavRow(
  icon: ImageVector,
  tint: Color,
  title: String,
  subtitle: String,
  testTag: String,
  onClick: () -> Unit,
) {
  val haptics = LocalHapticFeedback.current
  Row(
    Modifier.fillMaxWidth().heightIn(min = 64.dp)
      .clickable(role = Role.Button) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onClick()
      }
      .padding(horizontal = 16.dp, vertical = 12.dp)
      .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    MoreIconChip(icon, tint)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
      Text(title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
      if (subtitle.isNotBlank()) {
        Text(
          subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    Icon(
      Icons.AutoMirrored.Rounded.KeyboardArrowRight,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun MoreTile(
  icon: ImageVector,
  tint: Color,
  title: String,
  subtitle: String,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  subtitleTint: Color? = null,
) {
  Card(
    onClick = onClick,
    shape = RoundedCornerShape(PanelRadius.card),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = glassBorder(),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    modifier = modifier.heightIn(min = 108.dp).testTag(testTag),
  ) {
    Column(
      Modifier.fillMaxSize().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        MoreIconChip(icon, tint, size = 44.dp, iconSize = 23.dp)
        Icon(
          Icons.AutoMirrored.Rounded.KeyboardArrowRight,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(20.dp),
        )
      }
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          title,
          fontWeight = FontWeight.Bold,
          style = MaterialTheme.typography.titleSmall,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          subtitle,
          style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
          color = subtitleTint ?: MaterialTheme.colorScheme.onSurfaceVariant,
          fontWeight = if (subtitleTint != null) FontWeight.Bold else FontWeight.Normal,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun MorePill(icon: ImageVector, text: String, tint: Color) {
  Surface(
    shape = RoundedCornerShape(PanelRadius.pill),
    color = tint.copy(alpha = 0.12f),
  ) {
    Row(
      Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
      Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = tint,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/** Tile do checklist pré-reunião + folha de prontidão (lógica intacta). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PreflightTile(host: String, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  var open by remember { mutableStateOf(false) }
  var report by remember { mutableStateOf<JSONObject?>(null) }
  var loading by remember { mutableStateOf(false) }
  var failed by remember { mutableStateOf(false) }
  val scope = rememberCoroutineScope()
  fun load() {
    loading = true; failed = false
    scope.launch {
      RemoteApi().fetchJson(host, "/api/preflight")
        .onSuccess { report = it }
        .onFailure { failed = true }
      loading = false
    }
  }
  MoreTile(
    icon = Icons.Rounded.Checklist,
    tint = ext.treasures,
    title = context.str(R.string.more_checklist),
    subtitle = context.str(R.string.more_preflight_section),
    testTag = "more_preflight_button",
    onClick = { open = true; load() },
    modifier = modifier,
  )
  if (open) {
    ModalBottomSheet(
      onDismissRequest = { open = false },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
      LocalizedSheetContent(context) {
      Column(
        Modifier.fillMaxWidth().sheetCap().imePadding().verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        SheetHeaderRow(
          context = context,
          eyebrow = context.str(R.string.more_checklist_eyebrow),
          title = context.str(R.string.more_checklist),
          onClose = { open = false },
          closeTestTag = "more_checklist_close_button",
        )
        when {
          loading -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(context.str(R.string.more_checking))
          }
          failed -> Text(context.str(R.string.more_check_failed), color = ext.wine)
          report != null -> {
            val entries = mutableListOf<Pair<String, JSONObject>>()
            listOf("checks" to "", "items" to context.str(R.string.more_readiness_items))
              .forEach { (key, heading) ->
                val arr = report?.optJSONArray(key)
                if (arr != null) for (i in 0 until arr.length()) {
                  arr.optJSONObject(i)?.let { entries += heading to it }
                }
              }
            val pending = entries.count { it.second.optString("status") in setOf("warning", "error") }
            Text(
              if (pending == 0) context.str(R.string.more_all_ready)
              else context.str(
                R.string.more_pending_items,
                pending,
                if (pending == 1) context.str(R.string.more_item_singular)
                else context.str(R.string.more_item_plural),
              ),
              fontWeight = FontWeight.SemiBold,
            )
            if (entries.isEmpty()) Text(context.str(R.string.more_no_checks))
            var lastHeading = ""
            entries.forEach { (heading, entry) ->
              if (heading.isNotBlank() && heading != lastHeading) {
                lastHeading = heading
                SectionTitle(heading)
              }
              val status = entry.optString("status", "unknown")
              val (icon, tint) =
                when (status) {
                  "ok" -> Icons.Rounded.CheckCircle to ext.tealAccent
                  "warning" -> Icons.Rounded.WarningAmber to ext.ministry
                  "error" -> Icons.Rounded.ErrorOutline to ext.wine
                  else -> Icons.AutoMirrored.Rounded.HelpOutline to MaterialTheme.colorScheme.onSurfaceVariant
                }
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                  Text(
                    entry.optString("label").ifBlank {
                      entry.optString("title", context.str(R.string.more_check_fallback))
                    },
                    fontWeight = FontWeight.SemiBold,
                  )
                  val detail = entry.optString("detail")
                  if (detail.isNotBlank()) {
                    Text(
                      detail,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
                Text(
                  when (status) {
                    "ok" -> context.str(R.string.more_status_ready)
                    "warning" -> context.str(R.string.more_status_attention)
                    "error" -> context.str(R.string.more_status_fix)
                    else -> context.str(R.string.more_status_unverifiable)
                  },
                  fontWeight = FontWeight.Bold,
                  fontSize = 12.sp,
                  color = tint,
                )
              }
            }
          }
        }
        Spacer(Modifier.height(4.dp))
        Button(
          onClick = { load() },
          enabled = !loading,
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(context.str(R.string.more_check_again)) }
      }
      }
    }
  }
}

@Composable
internal fun MergedSwitchRow(
  title: String,
  body: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
  enabled: Boolean = true,
) = com.example.ui.SwitchRow(title, body, checked, onCheckedChange, testTag, enabled)
