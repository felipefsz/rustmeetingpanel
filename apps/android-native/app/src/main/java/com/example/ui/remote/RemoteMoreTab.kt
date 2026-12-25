package com.example.ui.remote

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import com.example.ui.TutorialSheet
import com.example.ui.shell.PanelSegmentedControl
import com.example.ui.shell.glassBorder
import com.example.ui.str
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.PanelRadius
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Aba Mais UNIFICADA (corrige duplicação entre MoreTab e MoreScreen):
 * - Reunião (semana/data + cântico de abertura no fim de semana).
 * - Sessão atual (PC, reunião, papel, perfil).
 * - Prontidão (título corrigido: more_preflight_section em vez de phase_idle!) +
 *   checklist pré-reunião acessível com ícones+rótulos (não só bolinha colorida).
 * - Aparência & Aparelho: Tema (Sistema/Claro/Escuro), Idioma (PT/EN/Sistema),
 *   Notificação do timer (switch mesclado), Reduzir transparência (switch mesclado).
 * - Congregação (troca segura com confirmação quando há item no ar).
 * - LowerCard conectado com onNotice.
 * - Escanear outro QR / Trocar de PC.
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
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val canOperate = session?.canOperate == true
  var showTutorial by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

  LazyColumn(
    Modifier.fillMaxSize().padding(horizontal = 16.dp),
    contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    item(key = "k1", contentType = "k1") {
      OutlinedButton(
        onClick = onOpenSettings,
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("more_open_settings_button"),
      ) {
        Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(context.str(R.string.more_open_settings))
      }
    }

    item(key = "k2", contentType = "k2") { SectionTitle(context.str(R.string.more_meeting_section)) }
    item(key = "k3", contentType = "k3") {
      OutlinedButton(
        onClick = onOpenWeek,
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("more_week_button"),
      ) { Text(context.str(R.string.more_choose_week_date)) }
    }
    item(key = "k4", contentType = "k4") {
      val modeOptions = listOf(
        "auto" to R.string.meeting_type_auto,
        "midweek" to R.string.meeting_type_midweek,
        "weekend" to R.string.meeting_type_weekend,
      )
      Card(
        shape = RoundedCornerShape(PanelRadius.card),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = glassBorder(),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(context.str(R.string.meeting_type_label), fontWeight = FontWeight.SemiBold)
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
    if (meetingIsWeekend(s)) {
      item(key = "k5", contentType = "k5") { OpeningSongRow(s, onOpenSong) }
    }

    item(key = "k6", contentType = "k6") {
      Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Card(
          onClick = onOpenLowerSheet,
          shape = RoundedCornerShape(PanelRadius.card),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = glassBorder(),
          modifier = Modifier.weight(1f).heightIn(min = 56.dp).testTag("more_lower_shortcut"),
        ) {
          Row(
            Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Rounded.Badge, contentDescription = null, tint = ext.tealAccent, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f)) {
              Text(context.str(R.string.lt_open_shortcut), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
              Text(
                "${s.overlay.speakers.count { it.name.isNotBlank() }}/${s.settings.speakerSlotCount.coerceAtLeast(1)}",
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
        Card(
          onClick = onOpenQrManager,
          shape = RoundedCornerShape(PanelRadius.card),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = glassBorder(),
          modifier = Modifier.weight(1f).heightIn(min = 56.dp).testTag("more_qr_shortcut"),
        ) {
          Row(
            Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = ext.tealAccent, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f)) {
              Text(context.str(R.string.qr_manager_title), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
              Text(
                if (s.overlay.mode == "qr" && s.overlay.visible) context.str(R.string.seal_on_air)
                else context.str(R.string.home_qr),
                style = MaterialTheme.typography.bodySmall,
                color = if (s.overlay.mode == "qr" && s.overlay.visible) ext.tealAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
      }
    }

    item(key = "k7", contentType = "k7") { SectionTitle(context.str(R.string.more_session_section)) }
    item(key = "k8", contentType = "k8") {
      Card(
        shape = RoundedCornerShape(PanelRadius.card),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = glassBorder(),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        val rows =
          listOf(
            context.str(R.string.more_pc, host),
            context.str(R.string.more_meeting, s.meeting?.label.orEmpty()),
            context.str(
              R.string.more_role,
              when {
                session?.canOperate == true -> context.str(R.string.seal_operate)
                session != null -> context.str(R.string.seal_view_only)
                else -> "—"
              },
            ),
            context.str(R.string.more_profile, s.activeProfile?.name.orEmpty()),
          )
        Column(Modifier.fillMaxWidth()) {
          rows.forEachIndexed { idx, line ->
            val label = line.substringBefore(":").trim()
            val value = line.substringAfter(":", "").trim().ifBlank { "—" }
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                modifier = Modifier.weight(1f),
              )
            }
            if (idx < rows.lastIndex) {
              HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = ext.hairline,
              )
            }
          }
        }
      }
    }



    item(key = "k9", contentType = "k9") { SectionTitle(context.str(R.string.more_congregation_section)) }
    item(key = "k10", contentType = "k10") {
      var confirmSwitch by remember { mutableStateOf<RemoteProfile?>(null) }
      Card(
        shape = RoundedCornerShape(PanelRadius.card),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = glassBorder(),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(Modifier.padding(vertical = 4.dp)) {
          if (s.profiles.isEmpty()) {
            Text(context.str(R.string.more_no_congregation), Modifier.padding(16.dp))
          }
          s.profiles.forEachIndexed { idx, profile ->
            if (idx > 0) {
              HorizontalDivider(
                color = ext.hairline.copy(alpha = 0.65f),
                modifier = Modifier.padding(start = 42.dp, end = 16.dp),
              )
            }
            val active = profile.id == s.activeProfileId
            Row(
              Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .combinedClickable(enabled = session?.canOperate == true && !active) {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  if (s.overlay.visible || mediaOnAir(s)) confirmSwitch = profile
                  else post(
                    "/api/profiles/switch",
                    JSONObject().put("id", profile.id),
                    context.str(R.string.more_congregation_notice, profile.congregationName.ifBlank { profile.name }),
                  )
                }
                .padding(horizontal = 16.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Box(
                Modifier.size(14.dp).clip(CircleShape)
                  .background(hexColor(profile.color, ext.tealAccent))
              )
              Spacer(Modifier.width(12.dp))
              Column(Modifier.weight(1f)) {
                Text(
                  profile.congregationName.ifBlank { profile.name },
                  fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                )
                if (profile.name.isNotBlank() && profile.name != profile.congregationName) {
                  Text(
                    profile.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
              if (active) {
                Icon(Icons.Rounded.Check, null, tint = ext.tealAccent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(context.str(R.string.more_active), fontWeight = FontWeight.Bold, color = ext.tealAccent)
              } else if (session?.canOperate == true) {
                Text(context.str(R.string.more_switch), color = ext.tealAccent, fontWeight = FontWeight.SemiBold)
              }
            }
          }
          if (session != null && !session.canOperate) {
            Text(
              context.str(R.string.more_congregation_view_only),
              Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
      confirmSwitch?.let { profile ->
        AlertDialog(
          onDismissRequest = { confirmSwitch = null },
          title = { Text(context.str(R.string.more_switch_congregation_q)) },
          text = {
            Text(
              context.str(
                R.string.more_switch_congregation_body,
                profile.congregationName.ifBlank { profile.name },
              )
            )
          },
          confirmButton = {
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
          },
          dismissButton = {
            TextButton(onClick = { confirmSwitch = null }) { Text(context.str(R.string.common_cancel)) }
          },
        )
      }
    }

    // Cabeçalho corrigido (antes usava phase_idle = "Antes de começar").
    item(key = "k11", contentType = "k11") { SectionTitle(context.str(R.string.more_preflight_section)) }
    item(key = "k12", contentType = "k12") {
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
      OutlinedButton(
        onClick = { open = true; load() },
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("more_preflight_button"),
      ) { Text(context.str(R.string.more_checklist)) }
      if (open) {
        ModalBottomSheet(
          onDismissRequest = { open = false },
          sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
          Column(
            Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
              .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              context.str(R.string.more_checklist_eyebrow),
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              color = ext.tealAccent,
            )
            Text(context.str(R.string.more_checklist), style = MaterialTheme.typography.titleLarge)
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
                      else -> Icons.Rounded.HelpOutline to MaterialTheme.colorScheme.onSurfaceVariant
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

    item(key = "k_help_title", contentType = "k_help_title") { SectionTitle(context.str(R.string.more_help_section)) }
    item(key = "k_help", contentType = "k_help") {
      Card(
        onClick = { showTutorial = true },
        shape = RoundedCornerShape(PanelRadius.card),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = glassBorder(),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("more_tutorial_button"),
      ) {
        Row(
          Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Icon(Icons.Rounded.HelpOutline, contentDescription = null, tint = ext.tealAccent, modifier = Modifier.size(22.dp))
          Column(Modifier.weight(1f)) {
            Text(context.str(R.string.tutorial_open), fontWeight = FontWeight.SemiBold)
            Text(
              context.str(R.string.tutorial_subtitle),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      if (showTutorial) TutorialSheet(onDismiss = { showTutorial = false })
    }
    item(key = "k13", contentType = "k13") {
      OutlinedButton(
        onClick = onScanNewQr,
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("more_scan_qr_button"),
      ) {
        Icon(Icons.Rounded.QrCodeScanner, null)
        Spacer(Modifier.width(8.dp))
        Text(context.str(R.string.more_scan_other_pc))
      }
    }
    item(key = "k14", contentType = "k14") {
      OutlinedButton(
        onClick = onChangePc,
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("more_switch_pc_button"),
      ) { Text(context.str(R.string.more_switch_pc)) }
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
