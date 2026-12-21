package com.example.ui.shell

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.UpdateChannel
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.update.UpdateSection
import com.example.update.UpdateUiState

/**
 * Aba Mais nativa (fase 2): aparelho + atualização + trocar/sair.
 * Tema/idioma/fonte do controle continuam na view web (segmento Lower)
 * até a fase 3 — registrado no inventário de paridade.
 * Cards no padrão do painel: superfície, linha fina, raio de controle,
 * régua de seção no topo.
 */
@Composable
fun MoreScreen(
  alias: String,
  host: String,
  online: Boolean,
  keepScreenOn: Boolean,
  liveNotificationEnabled: Boolean,
  updateState: UpdateUiState,
  themeChoice: String = "system",
  onSelectTheme: (String) -> Unit = {},
  languageChoice: String = "system",
  onSelectLanguage: (String) -> Unit = {},
  onRefreshInstallPermission: () -> Unit = {},
  onToggleKeepScreenOn: (Boolean) -> Unit,
  onToggleLiveNotification: (Boolean) -> Unit,
  onSelectChannel: (UpdateChannel) -> Unit,
  onToggleWifiOnly: (Boolean) -> Unit,
  onToggleReduceTransparency: (Boolean) -> Unit,
  onCheckUpdateNow: () -> Unit,
  onOpenUpdateOffer: () -> Unit,
  onChangePc: () -> Unit,
  onExitApp: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val ext = LocalMeetingPanelColors.current
  Box(
    modifier =
      modifier
        .fillMaxSize()
        .consumeTouches()
        .background(MaterialTheme.colorScheme.background)
        .imePadding()
        .testTag("more_screen"),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier =
        Modifier
          .widthIn(max = 560.dp)
          .fillMaxWidth()
          .statusBarsPadding()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp, vertical = 16.dp)
          .padding(bottom = 96.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Text(
        text = stringResource(R.string.shell_tab_more),
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.semantics { heading() },
      )

      PanelCard(accent = ext.treasures) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(
            modifier =
              Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(if (online) ext.online else ext.wine)
          )
          Spacer(modifier = Modifier.width(10.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = alias.ifBlank { host },
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text =
                stringResource(
                  if (online) R.string.more_pc_online else R.string.more_pc_offline,
                  host,
                ),
              style = MaterialTheme.typography.bodyMedium,
              color = ext.muted,
            )
          }
        }
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(
          onClick = onChangePc,
          modifier = Modifier.fillMaxWidth().height(48.dp).minimumInteractiveComponentSize().testTag("more_change_pc"),
          shape = MaterialTheme.shapes.small,
        ) {
          Text(stringResource(R.string.remote_change_pc))
        }
      }

      PanelCard(accent = ext.ministry) {
        Text(
          text = stringResource(R.string.more_device_title),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.semantics { heading() },
        )
        Spacer(modifier = Modifier.height(10.dp))
        // Tema do aparelho (persistido; sincroniza com o /remote web).
        Text(
          text = stringResource(R.string.more_theme_title),
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Surface(
          shape = MaterialTheme.shapes.small,
          color = ext.surfaceSoft,
          border = BorderStroke(1.dp, ext.hairline),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(modifier = Modifier.padding(4.dp).selectableGroup()) {
            listOf(
              "system" to R.string.more_theme_system,
              "light" to R.string.more_theme_light,
              "dark" to R.string.more_theme_dark,
            ).forEach { (choice, labelRes) ->
              val selected = choice == themeChoice
              Box(
                modifier =
                  Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(
                      if (selected) MaterialTheme.colorScheme.primary
                      else androidx.compose.ui.graphics.Color.Transparent
                    )
                    .selectable(selected = selected, role = Role.Tab) { onSelectTheme(choice) }
                    .padding(horizontal = 8.dp, vertical = 10.dp)
                    .testTag("more_theme_$choice"),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  text = stringResource(labelRes),
                  style = MaterialTheme.typography.labelLarge,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  color =
                    if (selected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
          text = stringResource(R.string.language_title),
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(6.dp))
        com.example.ui.LanguageSelector(
          languageChoice,
          onSelectLanguage,
          reduceTransparency = updateState.reduceTransparency,
        )
        Spacer(modifier = Modifier.height(6.dp))
        ToggleRow(
          title = stringResource(R.string.remote_keep_screen_on),
          body = stringResource(R.string.more_keep_screen_body),
          checked = keepScreenOn,
          onCheckedChange = onToggleKeepScreenOn,
          testTag = "more_keep_screen_toggle",
        )
        HorizontalDivider(color = ext.hairline)
        ToggleRow(
          title = stringResource(R.string.more_live_notif_title),
          body = stringResource(R.string.more_live_notif_body),
          checked = liveNotificationEnabled,
          onCheckedChange = onToggleLiveNotification,
          testTag = "more_live_notif_toggle",
        )
        HorizontalDivider(color = ext.hairline)
        ToggleRow(
          title = stringResource(R.string.more_reduce_transparency),
          body = stringResource(R.string.more_reduce_transparency_body),
          checked = updateState.reduceTransparency,
          onCheckedChange = onToggleReduceTransparency,
          testTag = "more_reduce_transparency_toggle",
        )
      }

      PanelCard(accent = ext.wine) {
        UpdateSection(
          state = updateState,
          onRefreshInstallPermission = onRefreshInstallPermission,
          onSelectChannel = onSelectChannel,
          onToggleWifiOnly = onToggleWifiOnly,
          onCheckNow = onCheckUpdateNow,
          onOpenOffer = onOpenUpdateOffer,
        )
      }

      Button(
        onClick = onExitApp,
        modifier = Modifier.fillMaxWidth().height(52.dp).minimumInteractiveComponentSize().testTag("more_exit_app"),
        shape = MaterialTheme.shapes.small,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = ext.wine,
            contentColor = androidx.compose.ui.graphics.Color.White,
          ),
      ) {
        Text(stringResource(R.string.remote_exit_close), fontWeight = FontWeight.Bold)
      }
    }
  }
}

@Composable
private fun PanelCard(
  accent: androidx.compose.ui.graphics.Color,
  content: @Composable () -> Unit,
) {
  val ext = LocalMeetingPanelColors.current
  Surface(
    shape = MaterialTheme.shapes.small,
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, ext.hairline),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column {
      // Régua de seção do painel (nunca cinza).
      Box(modifier = Modifier.fillMaxWidth().height(3.dp).background(accent))
      Column(modifier = Modifier.padding(16.dp)) { content() }
    }
  }
}

@Composable
private fun ToggleRow(
  title: String,
  body: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) {
  val ext = LocalMeetingPanelColors.current
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        // TalkBack: linha inteira é um switch só (merge + toggleable).
        .toggleable(value = checked, role = Role.Switch) { onCheckedChange(it) }
        .semantics(mergeDescendants = true) {}
        .padding(vertical = 8.dp)
        .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(text = body, style = MaterialTheme.typography.bodyMedium, color = ext.muted)
    }
    Spacer(modifier = Modifier.width(12.dp))
    Switch(checked = checked, onCheckedChange = null)
  }
}
