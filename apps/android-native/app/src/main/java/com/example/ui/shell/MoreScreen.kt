package com.example.ui.shell

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.StayCurrentPortrait
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.UpdateChannel
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.PanelRadius
import com.example.ui.update.UpdateSection
import com.example.update.UpdateUiState

/**
 * Aba Mais nativa — redesign bloco 29 (organização de app grande):
 * hero do PC com estado, aparelho agrupado (aparência + interruptores com
 * chip de ícone), atualização e sair como linha de perigo. Mesmas funções
 * e testTags; paleta intocada, régua de seção nunca cinza.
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
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.semantics { heading() },
      )

      // Hero do PC: identidade + estado + trocar, num card só.
      PanelCard(accent = ext.treasures) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          IconChip(Icons.Rounded.Computer, ext.treasures, size = 52.dp, iconSize = 27.dp)
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = alias.ifBlank { host },
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
              Box(
                modifier =
                  Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(if (online) ext.online else ext.wine)
              )
              Text(
                text =
                  stringResource(
                    if (online) R.string.more_pc_online else R.string.more_pc_offline,
                    host,
                  ),
                style = MaterialTheme.typography.bodyMedium,
                color = ext.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider(color = ext.hairline)
        NavRow(
          icon = Icons.Rounded.SwapHoriz,
          tint = ext.treasures,
          title = stringResource(R.string.remote_change_pc),
          testTag = "more_change_pc",
          onClick = onChangePc,
        )
      }

      // Este aparelho: aparência (tema/idioma) + interruptores agrupados.
      PanelCard(accent = ext.ministry) {
        CardHeader(
          icon = Icons.Rounded.Smartphone,
          tint = ext.ministry,
          title = stringResource(R.string.more_device_title),
        )
        Spacer(modifier = Modifier.height(16.dp))
        SubLabel(Icons.Rounded.Palette, ext.ministry, stringResource(R.string.more_theme_title))
        Spacer(modifier = Modifier.height(8.dp))
        Surface(
          shape = RoundedCornerShape(14.dp),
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
                    .clip(RoundedCornerShape(PanelRadius.button))
                    .background(
                      if (selected) MaterialTheme.colorScheme.primary
                      else Color.Transparent
                    )
                    .selectable(selected = selected, role = Role.Tab) { onSelectTheme(choice) }
                    .padding(horizontal = 8.dp, vertical = 10.dp)
                    .testTag("more_theme_$choice"),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  text = stringResource(labelRes),
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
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
        Spacer(modifier = Modifier.height(16.dp))
        SubLabel(Icons.Rounded.Language, ext.ministry, stringResource(R.string.language_title))
        Spacer(modifier = Modifier.height(8.dp))
        com.example.ui.LanguageSelector(
          languageChoice,
          onSelectLanguage,
          reduceTransparency = updateState.reduceTransparency,
        )
        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = ext.hairline)
        ToggleRow(
          icon = Icons.Rounded.StayCurrentPortrait,
          tint = ext.tealAccent,
          title = stringResource(R.string.remote_keep_screen_on),
          body = stringResource(R.string.more_keep_screen_body),
          checked = keepScreenOn,
          onCheckedChange = onToggleKeepScreenOn,
          testTag = "more_keep_screen_toggle",
        )
        HorizontalDivider(
          color = ext.hairline,
          modifier = Modifier.padding(start = 52.dp),
        )
        ToggleRow(
          icon = Icons.Rounded.NotificationsActive,
          tint = ext.ministry,
          title = stringResource(R.string.more_live_notif_title),
          body = stringResource(R.string.more_live_notif_body),
          checked = liveNotificationEnabled,
          onCheckedChange = onToggleLiveNotification,
          testTag = "more_live_notif_toggle",
        )
        HorizontalDivider(
          color = ext.hairline,
          modifier = Modifier.padding(start = 52.dp),
        )
        ToggleRow(
          icon = Icons.Rounded.Contrast,
          tint = ext.wine,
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

      // Sair: linha de perigo agrupada (não botão gigante solto).
      PanelCard(accent = null) {
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .heightIn(min = 60.dp)
              .minimumInteractiveComponentSize()
              .clickable(role = Role.Button, onClick = onExitApp)
              .padding(vertical = 6.dp)
              .testTag("more_exit_app"),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          IconChip(Icons.Rounded.PowerSettingsNew, ext.wine)
          Text(
            stringResource(R.string.remote_exit_close),
            fontWeight = FontWeight.Bold,
            color = ext.wine,
            modifier = Modifier.weight(1f),
          )
          Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = ext.wine.copy(alpha = 0.7f),
          )
        }
      }
    }
  }
}

@Composable
private fun PanelCard(
  accent: Color?,
  content: @Composable () -> Unit,
) {
  val ext = LocalMeetingPanelColors.current
  Surface(
    shape = RoundedCornerShape(PanelRadius.card),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, ext.hairline),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(Modifier.clip(RoundedCornerShape(PanelRadius.card))) {
      // Régua de seção do painel (nunca cinza).
      if (accent != null) {
        Box(modifier = Modifier.fillMaxWidth().height(3.dp).background(accent))
      }
      Column(modifier = Modifier.padding(16.dp)) { content() }
    }
  }
}

@Composable
private fun IconChip(icon: ImageVector, tint: Color, size: Dp = 40.dp, iconSize: Dp = 21.dp) {
  Box(
    Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.13f)),
    contentAlignment = Alignment.Center,
  ) {
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(iconSize))
  }
}

@Composable
private fun CardHeader(icon: ImageVector, tint: Color, title: String) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    IconChip(icon, tint, size = 44.dp, iconSize = 23.dp)
    Text(
      text = title,
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.Bold,
      color = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.semantics { heading() },
    )
  }
}

@Composable
private fun SubLabel(icon: ImageVector, tint: Color, text: String) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
    Text(
      text = text,
      style = MaterialTheme.typography.titleSmall,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}

@Composable
private fun NavRow(
  icon: ImageVector,
  tint: Color,
  title: String,
  testTag: String,
  onClick: () -> Unit,
) {
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .heightIn(min = 56.dp)
        .minimumInteractiveComponentSize()
        .clip(RoundedCornerShape(PanelRadius.button))
        .clickable(role = Role.Button, onClick = onClick)
        .padding(vertical = 8.dp)
        .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    IconChip(icon, tint)
    Text(
      title,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.weight(1f),
    )
    Icon(
      Icons.AutoMirrored.Rounded.KeyboardArrowRight,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun ToggleRow(
  icon: ImageVector,
  tint: Color,
  title: String,
  body: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) = com.example.ui.SwitchRow(
  title = title,
  body = body,
  checked = checked,
  onCheckedChange = onCheckedChange,
  testTag = testTag,
  leading = { IconChip(icon, tint) },
)
