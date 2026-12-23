package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.panelSwitchColors

/**
 * Linha de switch ÚNICA do app (bloco 20): texto (título+descrição
 * como bloco) alinhado ao centro vertical do switch em todos os
 * lugares — antes cada tela montava a sua e o alinhamento variava.
 * Linha inteira é um switch só p/ TalkBack (merge + toggleable).
 */
@Composable
internal fun SwitchRow(
  title: String,
  body: String = "",
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String = "",
  enabled: Boolean = true,
  leading: (@Composable () -> Unit)? = null,
) {
  val ext = LocalMeetingPanelColors.current
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .heightIn(min = 56.dp)
        .toggleable(value = checked, enabled = enabled, role = Role.Switch) {
          onCheckedChange(it)
        }
        .semantics(mergeDescendants = true) {}
        .padding(vertical = 6.dp)
        .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    leading?.invoke()
    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.Center,
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color =
          if (enabled) MaterialTheme.colorScheme.onSurface
          else MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (body.isNotBlank()) {
        Text(
          text = body,
          style = MaterialTheme.typography.bodySmall,
          color = ext.muted,
        )
      }
    }
    Switch(
      checked = checked,
      onCheckedChange = null,
      enabled = enabled,
      colors = panelSwitchColors(),
      modifier = Modifier.align(Alignment.CenterVertically),
    )
  }
}
