package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ConnectionTestState
import com.example.R
import com.example.StepStatus
import com.example.data.SavedPc
import com.example.ui.shell.glassBorder
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.PanelRadius
import java.text.DateFormat
import java.util.Date

@Composable
fun QuickReconnectCard(
  pc: SavedPc,
  showIp: Boolean,
  enabled: Boolean,
  onReconnect: () -> Unit,
) {
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val primaryLabel = pc.alias.ifBlank { pc.host }

  Surface(
    modifier = Modifier.fillMaxWidth().testTag("quick_reconnect_card"),
    shape = RoundedCornerShape(PanelRadius.card),
    color = MaterialTheme.colorScheme.primaryContainer,
    border = BorderStroke(1.dp, ext.tealAccent.copy(alpha = 0.28f)),
    shadowElevation = 2.dp,
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Box(
          modifier =
            Modifier
              .size(10.dp)
              .clip(CircleShape)
              .background(ext.online)
        )
        Text(
          text = stringResource(R.string.quick_reconnect_eyebrow),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
      }

      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = primaryLabel,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (pc.alias.isNotBlank() && showIp) {
          Text(
            text = pc.host,
            style = MaterialTheme.typography.bodyMedium,
            color = ext.muted,
          )
        }
        if (pc.lastMeetingLabel.isNotBlank()) {
          Text(
            text = pc.lastMeetingLabel,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Button(
        onClick = {
          haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onReconnect()
        },
        enabled = enabled,
        modifier =
          Modifier
            .fillMaxWidth()
            .height(48.dp)
            .minimumInteractiveComponentSize()
            .testTag("quick_reconnect_button"),
        shape = MaterialTheme.shapes.small,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
      ) {
        Icon(
          imageVector = Icons.Rounded.Bolt,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = stringResource(R.string.quick_reconnect_button),
          style = MaterialTheme.typography.labelLarge,
        )
      }
    }
  }
}

@Composable
fun ConnectionTestCard(
  state: ConnectionTestState,
  enabled: Boolean,
  onRunTest: () -> Unit,
  onScanQrClick: () -> Unit,
) {
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current

  Surface(
    modifier = Modifier.fillMaxWidth().testTag("connection_test_card"),
    shape = RoundedCornerShape(PanelRadius.card),
    color = MaterialTheme.colorScheme.surface,
    border = glassBorder(),
    shadowElevation = 2.dp,
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = stringResource(R.string.conn_test_title).uppercase(),
          style = MaterialTheme.typography.labelSmall,
          color = ext.muted,
        )
        OutlinedButton(
          onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onRunTest()
          },
          enabled = enabled && !state.isRunning,
          modifier =
            Modifier
              .minimumInteractiveComponentSize()
              .testTag("run_connection_test_button"),
          shape = MaterialTheme.shapes.small,
        ) {
          if (state.isRunning) {
            CircularProgressIndicator(
              modifier = Modifier.size(14.dp),
              strokeWidth = 2.dp,
              color = ext.tealAccent,
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.conn_test_running))
          } else {
            Text(stringResource(R.string.conn_test_button))
          }
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ConnectionStepRow(
          label = stringResource(R.string.conn_test_step_wifi),
          status = state.wifiStatus,
          detail = null,
          testTag = "conn_test_step_wifi",
        )
        ConnectionStepRow(
          label = stringResource(R.string.conn_test_step_pc),
          status = state.pcStatus,
          detail =
            when {
              state.needsAddressHint -> stringResource(R.string.conn_test_need_ip)
              state.targetHost != null && state.pcStatus != StepStatus.IDLE -> state.targetHost
              else -> null
            },
          testTag = "conn_test_step_pc",
        )
        ConnectionStepRow(
          label = stringResource(R.string.conn_test_step_session),
          status = state.sessionStatus,
          detail =
            when {
              state.sessionStatus == StepStatus.PASSED ->
                stringResource(R.string.conn_test_session_ok)
              state.sessionStatus == StepStatus.FAILED && state.sessionValid == false ->
                stringResource(R.string.conn_test_session_needed)
              else -> null
            },
          testTag = "conn_test_step_session",
        )
      }

      if (state.sessionStatus == StepStatus.FAILED && state.sessionValid == false) {
        TextButton(
          onClick = onScanQrClick,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("conn_test_scan_qr_button"),
        ) {
          Text(
            text = stringResource(R.string.remote_scan_new),
            fontWeight = FontWeight.Bold,
            color = ext.tealAccent,
          )
        }
      }
    }
  }
}

@Composable
private fun ConnectionStepRow(
  label: String,
  status: StepStatus,
  detail: String?,
  testTag: String,
) {
  val ext = LocalMeetingPanelColors.current
  Row(
    modifier = Modifier.fillMaxWidth().testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    when (status) {
      StepStatus.IDLE -> {
        Icon(
          imageVector = Icons.Rounded.RadioButtonUnchecked,
          contentDescription = null,
          tint = ext.muted.copy(alpha = 0.65f),
          modifier = Modifier.size(18.dp),
        )
      }
      StepStatus.RUNNING -> {
        CircularProgressIndicator(
          modifier = Modifier.size(18.dp),
          strokeWidth = 2.dp,
          color = ext.amber,
        )
      }
      StepStatus.PASSED -> {
        Icon(
          imageVector = Icons.Rounded.CheckCircle,
          contentDescription = null,
          tint = ext.online,
          modifier = Modifier.size(18.dp),
        )
      }
      StepStatus.FAILED -> {
        Icon(
          imageVector = Icons.Rounded.Close,
          contentDescription = null,
          tint = ext.wine,
          modifier = Modifier.size(18.dp),
        )
      }
    }

    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = if (status == StepStatus.PASSED) FontWeight.SemiBold else FontWeight.Normal,
        color =
          when (status) {
            StepStatus.FAILED -> ext.wine
            StepStatus.IDLE -> ext.muted
            else -> MaterialTheme.colorScheme.onSurface
          },
      )
      if (!detail.isNullOrBlank()) {
        Text(
          text = detail,
          style = MaterialTheme.typography.bodySmall,
          color = if (status == StepStatus.FAILED) ext.wine else ext.muted,
        )
      }
    }
  }
}

@Composable
fun RolesAndSecurityCard() {
  val ext = LocalMeetingPanelColors.current
  var expanded by remember { mutableStateOf(false) }

  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(PanelRadius.card),
    color = MaterialTheme.colorScheme.surface,
    border = glassBorder(),
    shadowElevation = 2.dp,
  ) {
    Column {
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable { expanded = !expanded }
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("roles_guide_toggle"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = stringResource(R.string.roles_guide_title),
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.weight(1f),
        )
        Icon(
          imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
          contentDescription = null,
          tint = ext.muted,
        )
      }

      AnimatedVisibility(
        visible = expanded,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
      ) {
        Column(
          modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          HorizontalDivider(color = ext.hairline)

          Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
          ) {
            Icon(
              imageVector = Icons.Rounded.TouchApp,
              contentDescription = null,
              tint = ext.treasures,
              modifier = Modifier.padding(top = 2.dp).size(18.dp),
            )
            Column {
              Text(
                text = stringResource(R.string.role_operate_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = stringResource(R.string.role_operate_body),
                style = MaterialTheme.typography.bodyMedium,
                color = ext.muted,
              )
            }
          }

          Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
          ) {
            Icon(
              imageVector = Icons.Rounded.Visibility,
              contentDescription = null,
              tint = ext.ministry,
              modifier = Modifier.padding(top = 2.dp).size(18.dp),
            )
            Column {
              Text(
                text = stringResource(R.string.role_view_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = stringResource(R.string.role_view_body),
                style = MaterialTheme.typography.bodyMedium,
                color = ext.muted,
              )
            }
          }

          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
            color = ext.wineSoft,
            border = BorderStroke(1.dp, ext.wine.copy(alpha = 0.4f)),
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              verticalAlignment = Alignment.Top,
            ) {
              Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = ext.wine,
                modifier = Modifier.padding(top = 1.dp).size(18.dp),
              )
              Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  text = stringResource(R.string.lan_warning_title),
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = stringResource(R.string.lan_warning_body),
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun SavedPcsSection(
  savedPcs: List<SavedPc>,
  reachability: Map<String, Boolean?>,
  sessionValidity: Map<String, Boolean?>,
  showIp: Boolean,
  enabled: Boolean,
  onToggleShowIp: () -> Unit,
  onSavedPcClick: (String) -> Unit,
  onRenamePc: (host: String, alias: String) -> Unit,
  onUnpairPcClick: (String) -> Unit,
) {
  val ext = LocalMeetingPanelColors.current
  var editingPc by remember { mutableStateOf<SavedPc?>(null) }

  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(PanelRadius.card),
    color = MaterialTheme.colorScheme.surface,
    border = glassBorder(),
    shadowElevation = 2.dp,
  ) {
    Column(modifier = Modifier.padding(top = 12.dp, bottom = 6.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = stringResource(R.string.saved_pcs_title).uppercase(),
          style = MaterialTheme.typography.labelSmall,
          color = ext.muted,
        )
        TextButton(
          onClick = onToggleShowIp,
          modifier =
            Modifier
              .minimumInteractiveComponentSize()
              .testTag("toggle_show_ip_button"),
        ) {
          Text(
            text = stringResource(if (showIp) R.string.hide_ip_toggle else R.string.show_ip_toggle),
            color = ext.tealAccent,
            style = MaterialTheme.typography.labelMedium,
          )
        }
      }

      savedPcs.forEachIndexed { idx, pc ->
        if (idx > 0) {
          HorizontalDivider(
            color = ext.hairline.copy(alpha = 0.65f),
            modifier = Modifier.padding(start = 38.dp, end = 16.dp),
          )
        }
        SavedPcRow(
          pc = pc,
          reachable = reachability[pc.host],
          sessionValid = sessionValidity[pc.host],
          showIp = showIp,
          enabled = enabled,
          onConnect = { onSavedPcClick(pc.host) },
          onEditAlias = { editingPc = pc },
          onUnpair = { onUnpairPcClick(pc.host) },
        )
      }
    }
  }

  editingPc?.let { target ->
    AliasEditDialog(
      pc = target,
      onDismiss = { editingPc = null },
      onSave = { newAlias ->
        onRenamePc(target.host, newAlias)
        editingPc = null
      },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SavedPcRow(
  pc: SavedPc,
  reachable: Boolean?,
  sessionValid: Boolean?,
  showIp: Boolean,
  enabled: Boolean,
  onConnect: () -> Unit,
  onEditAlias: () -> Unit,
  onUnpair: () -> Unit,
) {
  val ext = LocalMeetingPanelColors.current
  val formattedDate =
    remember(pc.lastUsedEpochMs) {
      if (pc.lastUsedEpochMs > 0L) {
        DateFormat.getDateInstance(DateFormat.SHORT).format(Date(pc.lastUsedEpochMs))
      } else {
        null
      }
    }

  val dotColor: Color =
    when (reachable) {
      true -> ext.online
      null -> ext.amber
      false -> ext.muted
    }

  val displayTitle = pc.alias.ifBlank { pc.host }

  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .clickable(enabled = enabled, onClick = onConnect)
        .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp)
        .testTag("saved_pc_${pc.host}"),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Box(
          modifier =
            Modifier
              .size(10.dp)
              .clip(CircleShape)
              .background(dotColor)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = displayTitle,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          if (pc.alias.isNotBlank() && showIp) {
            Text(
              text = pc.host,
              style = MaterialTheme.typography.bodySmall,
              color = ext.muted,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Text(
            text =
              if (formattedDate != null) stringResource(R.string.last_used_prefix, formattedDate)
              else stringResource(R.string.saved_on_device),
            style = MaterialTheme.typography.bodySmall,
            color = ext.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        IconButton(
          onClick = onEditAlias,
          enabled = enabled,
          modifier =
            Modifier
              .minimumInteractiveComponentSize()
              .testTag("edit_alias_${pc.host}"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Edit,
            contentDescription = stringResource(R.string.edit_alias_cd),
            tint = ext.muted,
            modifier = Modifier.size(18.dp),
          )
        }

        TextButton(
          onClick = onUnpair,
          enabled = enabled,
          contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
          modifier =
            Modifier
              .minimumInteractiveComponentSize()
              .testTag("unpair_pc_${pc.host}"),
        ) {
          // softWrap=false: sem isso o botão era espremido pela coluna
          // do título e "Desparear" quebrava letra a letra (vertical).
          Text(
            text = stringResource(R.string.unpair_pc),
            color = ext.wine,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
          )
        }
      }

      if (pc.lastMeetingLabel.isNotBlank() || sessionValid != null) {
        // FlowRow: selo da reunião + "Sessão ativa neste aparelho"
        // lado a lado quando cabe; sem espaço (retrato estreito/
        // fonte grande) o texto desce inteiro p/ linha de baixo em
        // vez de espremer letra a letra na vertical.
        FlowRow(
          modifier = Modifier.padding(start = 20.dp, bottom = 4.dp).fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
          itemVerticalAlignment = Alignment.CenterVertically,
        ) {
          if (pc.lastMeetingLabel.isNotBlank()) {
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = MaterialTheme.colorScheme.primaryContainer,
            ) {
              Text(
                text = pc.lastMeetingLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
              )
            }
          }
          if (sessionValid == true) {
            Text(
              text = stringResource(R.string.conn_test_session_ok),
              style = MaterialTheme.typography.labelSmall,
              color = ext.online,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          } else if (sessionValid == false) {
            // Claro, não discreto (bloco 36): sessão expirada/revogada
            // precisa ser vista antes do toque, em qualquer estado de
            // alcance — era labelSmall âmbar e só com o PC alcançável.
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = ext.wineSoft,
            ) {
              Text(
                text = stringResource(R.string.conn_test_session_needed),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = ext.wine,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              )
            }
          }
        }
      }
    }
}

@Composable
private fun AliasEditDialog(
  pc: SavedPc,
  onDismiss: () -> Unit,
  onSave: (String) -> Unit,
) {
  var text by remember(pc.host) { mutableStateOf(pc.alias) }
  // Capturado fora do diálogo (janela nova) p/ o idioma do app valer dentro.
  val context = LocalContext.current
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { LocalizedSheetContent(context) { Text(stringResource(R.string.edit_alias_title)) } },
    text = {
      LocalizedSheetContent(context) {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = pc.host,
          style = MaterialTheme.typography.bodySmall,
          color = LocalMeetingPanelColors.current.muted,
        )
        OutlinedTextField(
          value = text,
          onValueChange = { if (it.length <= 40) text = it },
          singleLine = true,
          placeholder = { Text(stringResource(R.string.edit_alias_hint)) },
          modifier = Modifier.fillMaxWidth().testTag("alias_input_field"),
        )
      }
      }
    },
    confirmButton = {
      LocalizedSheetContent(context) {
      Button(
        onClick = { onSave(text) },
        modifier = Modifier.minimumInteractiveComponentSize().testTag("alias_save_button"),
      ) {
        Text(stringResource(R.string.edit_alias_save))
      }
      }
    },
    dismissButton = {
      LocalizedSheetContent(context) {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("alias_cancel_button"),
      ) {
        Text(stringResource(R.string.edit_alias_cancel))
      }
      }
    },
  )
}

@Composable
fun SecurityAndSystemCard(
  biometricLockEnabled: Boolean,
  biometricSupported: Boolean,
  canPinQuickTile: Boolean,
  tileFeedbackRes: Int?,
  biometricUnavailableShown: Boolean,
  onToggleBiometricLock: (Boolean) -> Unit,
  onPinQuickTileClick: () -> Unit,
) {
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current

  Surface(
    modifier = Modifier.fillMaxWidth().testTag("security_and_system_card"),
    shape = RoundedCornerShape(PanelRadius.card),
    color = MaterialTheme.colorScheme.surface,
    border = glassBorder(),
    shadowElevation = 2.dp,
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = stringResource(R.string.security_section_title).uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = ext.muted,
      )

      com.example.ui.SwitchRow(
        title = stringResource(R.string.biometric_lock_title),
        body = stringResource(R.string.biometric_lock_body),
        checked = biometricLockEnabled,
        onCheckedChange = { next ->
          haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onToggleBiometricLock(next)
        },
        testTag = "biometric_lock_switch",
        leading = {
          Box(
            modifier =
              Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                  if (biometricLockEnabled) ext.tealAccent.copy(alpha = 0.14f)
                  else ext.surfaceSoft
                ),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.Fingerprint,
              contentDescription = null,
              tint = if (biometricLockEnabled) ext.tealAccent else ext.muted,
              modifier = Modifier.size(21.dp),
            )
          }
        },
      )

      if (biometricUnavailableShown || !biometricSupported) {
        Text(
          text = stringResource(R.string.biometric_unavailable_msg),
          style = MaterialTheme.typography.bodySmall,
          color = if (biometricUnavailableShown) MaterialTheme.colorScheme.error else ext.muted,
          modifier = Modifier.testTag("biometric_unavailable_text"),
        )
      }

      if (canPinQuickTile) {
        HorizontalDivider(color = ext.hairline)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = stringResource(R.string.tile_pin_hint),
            style = MaterialTheme.typography.bodySmall,
            color = ext.muted,
          )
          OutlinedButton(
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onPinQuickTileClick()
            },
            modifier =
              Modifier
                .fillMaxWidth()
                .height(48.dp)
                .minimumInteractiveComponentSize()
                .testTag("pin_quick_tile_button"),
            shape = MaterialTheme.shapes.small,
          ) {
            Icon(
              imageVector = Icons.Rounded.DashboardCustomize,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.tile_pin_button))
          }
          if (tileFeedbackRes != null) {
            Text(
              text = stringResource(tileFeedbackRes),
              style = MaterialTheme.typography.bodySmall,
              color = ext.tealAccent,
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier.testTag("tile_pin_feedback"),
            )
          }
        }
      }
    }
  }
}
