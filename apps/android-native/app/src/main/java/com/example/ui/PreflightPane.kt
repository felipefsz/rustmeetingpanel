package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.PreflightUiState
import com.example.R
import com.example.network.CalendarInfo
import com.example.network.PreflightCheckItem
import com.example.network.PreflightMediaItem
import com.example.network.PreflightReport
import com.example.ui.shell.glassBorder
import com.example.ui.theme.EditorialSerifFontFamily
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.PanelRadius

@Composable
fun PreflightPane(
  state: PreflightUiState,
  aliasForHost: (String) -> String,
  onRefreshClick: () -> Unit,
  onScanQrClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val isLoading = state is PreflightUiState.Loading

  Column(
    modifier = modifier.fillMaxWidth().testTag("preflight_pane"),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Surface(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(PanelRadius.card),
      color = MaterialTheme.colorScheme.surface,
      border = glassBorder(),
      shadowElevation = 2.dp,
    ) {
      Column(
        modifier = Modifier.padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = stringResource(R.string.preflight_eyebrow),
              style = MaterialTheme.typography.labelSmall,
              color = ext.muted,
            )
            if (state is PreflightUiState.Loaded) {
              Text(
                text = aliasForHost(state.host),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }

          OutlinedButton(
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onRefreshClick()
            },
            enabled = !isLoading,
            modifier =
              Modifier
                .minimumInteractiveComponentSize()
                .testTag("preflight_refresh_button"),
            shape = MaterialTheme.shapes.small,
          ) {
            if (isLoading) {
              CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 2.dp,
                color = ext.tealAccent,
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(stringResource(R.string.preflight_refreshing))
            } else {
              Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(stringResource(R.string.preflight_refresh_button))
            }
          }
        }

        when (state) {
          PreflightUiState.Idle -> {
            Text(
              text = stringResource(R.string.preflight_no_pc),
              style = MaterialTheme.typography.bodyMedium,
              color = ext.muted,
            )
          }
          PreflightUiState.Loading -> {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = ext.tealAccent,
              )
              Text(
                text = stringResource(R.string.preflight_refreshing),
                style = MaterialTheme.typography.bodyMedium,
                color = ext.muted,
              )
            }
          }
          is PreflightUiState.NeedsPairing -> {
            Text(
              text = stringResource(R.string.preflight_needs_pairing),
              style = MaterialTheme.typography.bodyMedium,
              color = ext.amber,
            )
            Button(
              onClick = onScanQrClick,
              modifier =
                Modifier
                  .fillMaxWidth()
                  .height(48.dp)
                  .minimumInteractiveComponentSize()
                  .testTag("preflight_scan_qr_button"),
              shape = MaterialTheme.shapes.small,
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = MaterialTheme.colorScheme.primary,
                  contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
              Icon(
                imageVector = Icons.Rounded.QrCodeScanner,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(stringResource(R.string.scan_qr_button))
            }
          }
          is PreflightUiState.Unreachable -> {
            Text(
              text = stringResource(R.string.preflight_unreachable, state.host),
              style = MaterialTheme.typography.bodyMedium,
              color = ext.wine,
            )
          }
          is PreflightUiState.Loaded -> {
            CalendarSummaryBlock(calendar = state.calendar)
            HorizontalDivider(color = ext.hairline)
            ChecksSummaryBlock(report = state.preflight)
            if (state.preflight != null) {
              HorizontalDivider(color = ext.hairline)
              MediaSummaryBlock(items = state.preflight.items)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CalendarSummaryBlock(calendar: CalendarInfo?) {
  val ext = LocalMeetingPanelColors.current
  Column(
    modifier = Modifier.fillMaxWidth().testTag("calendar_section"),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.CalendarMonth,
        contentDescription = null,
        tint = ext.tealAccent,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = stringResource(R.string.calendar_section_title),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }

    if (calendar == null ||
      (calendar.memorialDate.isBlank() && calendar.yearText.isBlank() && calendar.dailyText.isBlank())
    ) {
      Text(
        text = stringResource(R.string.calendar_empty),
        style = MaterialTheme.typography.bodyMedium,
        color = ext.muted,
      )
    } else {
      val days = calendar.memorialDays
      if (calendar.memorialDate.isNotBlank() && days != null) {
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = MaterialTheme.colorScheme.primaryContainer,
        ) {
          Text(
            text =
              if (days <= 0L) {
                stringResource(R.string.calendar_memorial_today, calendar.memorialDate)
              } else {
                stringResource(R.string.calendar_memorial_days, days, calendar.memorialDate)
              },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      if (calendar.yearText.isNotBlank()) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text = stringResource(R.string.calendar_year_text_label).uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = ext.tealAccent,
          )
          Text(
            text = calendar.yearText,
            style =
              MaterialTheme.typography.bodyLarge.copy(
                fontFamily = EditorialSerifFontFamily,
                fontWeight = FontWeight.Medium,
              ),
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
      }

      if (calendar.dailyText.isNotBlank()) {
        if (calendar.yearText.isNotBlank()) {
          HorizontalDivider(color = ext.hairline.copy(alpha = 0.65f))
        }
        Column(
          modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text = stringResource(R.string.calendar_daily_text_label).uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = ext.muted,
          )
          Text(
            text = calendar.dailyText,
            style =
              MaterialTheme.typography.bodyMedium.copy(
                fontFamily = EditorialSerifFontFamily,
              ),
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
      }
    }
  }
}

@Composable
private fun ChecksSummaryBlock(report: PreflightReport?) {
  val ext = LocalMeetingPanelColors.current
  Column(
    modifier = Modifier.fillMaxWidth().testTag("preflight_checks_section"),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(
      text = stringResource(R.string.preflight_checks_title),
      style = MaterialTheme.typography.titleSmall,
      color = MaterialTheme.colorScheme.onSurface,
    )
    if (report == null || report.checks.isEmpty()) {
      Text(
        text = stringResource(R.string.preflight_needs_pairing),
        style = MaterialTheme.typography.bodyMedium,
        color = ext.muted,
      )
    } else {
      report.checks.forEach { check ->
        PreflightCheckRow(check = check)
      }
    }
  }
}

@Composable
private fun PreflightCheckRow(check: PreflightCheckItem) {
  val ext = LocalMeetingPanelColors.current
  val (icon, tint) = statusVisuals(check.status)
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.Top,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = tint,
      modifier = Modifier.padding(top = 2.dp).size(18.dp),
    )
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text = check.label.ifBlank { check.id },
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
      )
      if (check.detail.isNotBlank()) {
        Text(
          text = check.detail,
          style = MaterialTheme.typography.bodySmall,
          color = ext.muted,
        )
      }
    }
  }
}

@Composable
private fun MediaSummaryBlock(items: List<PreflightMediaItem>) {
  val ext = LocalMeetingPanelColors.current
  Column(
    modifier = Modifier.fillMaxWidth().testTag("preflight_media_section"),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.MusicNote,
        contentDescription = null,
        tint = ext.ministry,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = stringResource(R.string.preflight_media_title, items.size),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
    if (items.isEmpty()) {
      Text(
        text = stringResource(R.string.preflight_media_empty),
        style = MaterialTheme.typography.bodyMedium,
        color = ext.muted,
      )
    } else {
      items.forEachIndexed { idx, item ->
        val (_, tint) = statusVisuals(item.status)
        if (idx > 0) {
          HorizontalDivider(
            color = ext.hairline.copy(alpha = 0.65f),
            modifier = Modifier.padding(start = 18.dp),
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Box(
            modifier =
              Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(tint)
          )
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = item.title.ifBlank { item.id },
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            if (item.detail.isNotBlank()) {
              Text(
                text = item.detail,
                style = MaterialTheme.typography.bodySmall,
                color = tint,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun statusVisuals(status: String): Pair<ImageVector, Color> {
  val ext = LocalMeetingPanelColors.current
  return when (status.lowercase()) {
    "ok" -> Icons.Rounded.CheckCircle to ext.online
    "warning" -> Icons.Rounded.WarningAmber to ext.amber
    "error" -> Icons.Rounded.ErrorOutline to ext.wine
    else -> Icons.AutoMirrored.Rounded.HelpOutline to ext.muted
  }
}
