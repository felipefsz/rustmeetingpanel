package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.shell.glassBorder
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.PanelMotion
import com.example.ui.theme.PanelRadius

/**
 * Ajuda/tutorial do app (bloco 28): seções em accordion — abrir uma
 * fecha a outra — no padrão Astryx/Meta/Google de ajuda agrupada,
 * com a paleta e os raios do painel. Acessível da guia Mais e das
 * configurações da tela inicial.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TutorialSheet(onDismiss: () -> Unit) {
  // Capturar ANTES do sheet (outra janela), senão o idioma do app se perde.
  val context = LocalContext.current
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor = MaterialTheme.colorScheme.background,
    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
  ) { TutorialContent(context) }
}

@Composable
fun TutorialContent(context: android.content.Context = LocalContext.current) {
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  // Accordion: só uma seção aberta por vez.
  var openSection by rememberSaveable { mutableStateOf<String?>("connect") }
  val sections =
    listOf(
      Triple("connect", R.string.tutorial_connect_title, R.string.tutorial_connect_body) to ext.treasures,
      Triple("meeting", R.string.tutorial_meeting_title, R.string.tutorial_meeting_body) to ext.ministry,
      Triple("media", R.string.tutorial_media_title, R.string.tutorial_media_body) to ext.wine,
      Triple("parts", R.string.tutorial_parts_title, R.string.tutorial_parts_body) to ext.treasures,
      Triple("timer", R.string.tutorial_timer_title, R.string.tutorial_timer_body) to ext.ministry,
      Triple("trouble", R.string.tutorial_trouble_title, R.string.tutorial_trouble_body) to ext.wine,
    )
  CompositionLocalProvider(
      LocalContext provides context,
      LocalConfiguration provides context.resources.configuration,
    ) {
      Column(
        modifier =
          Modifier.fillMaxWidth()
            .sheetCap()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
            .testTag("tutorial_sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(
            Modifier.size(44.dp).clip(CircleShape).background(ext.treasures.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              Icons.AutoMirrored.Rounded.HelpOutline,
              contentDescription = null,
              tint = ext.tealAccent,
              modifier = Modifier.size(24.dp),
            )
          }
          Spacer(Modifier.width(12.dp))
          Column(Modifier.weight(1f)) {
            Text(
              stringResource(R.string.tutorial_eyebrow),
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              color = ext.tealAccent,
            )
            Text(
              stringResource(R.string.tutorial_title),
              style = MaterialTheme.typography.headlineSmall,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.semantics { heading() },
            )
          }
        }
        Text(
          stringResource(R.string.tutorial_intro),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
          shape = RoundedCornerShape(PanelRadius.card),
          color = MaterialTheme.colorScheme.surface,
          border = glassBorder(),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column {
            sections.forEachIndexed { index, (section, accent) ->
              val (id, titleRes, bodyRes) = section
              val expanded = openSection == id
              if (index > 0) HorizontalDivider(color = ext.hairline, modifier = Modifier.padding(horizontal = 16.dp))
              Row(
                Modifier.fillMaxWidth()
                  .heightIn(min = 56.dp)
                  .semantics(mergeDescendants = true) {
                    role = Role.Button
                    stateDescription =
                      context.getString(
                        if (expanded) R.string.category_expanded_state
                        else R.string.category_collapsed_state
                      )
                  }
                  .clickable {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    openSection = if (expanded) null else id
                  }
                  .padding(horizontal = 16.dp, vertical = 12.dp)
                  .testTag("tutorial_section_$id"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Box(Modifier.width(18.dp).height(3.dp).clip(CircleShape).background(accent))
                Text(
                  stringResource(titleRes),
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                  modifier = Modifier.weight(1f),
                )
                Icon(
                  if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                  contentDescription = null,
                  tint = ext.tealAccent,
                )
              }
              AnimatedVisibility(
                visible = expanded,
                enter =
                  expandVertically(tween(PanelMotion.STANDARD_MS, easing = PanelMotion.ease)) +
                    fadeIn(tween(PanelMotion.QUICK_MS, easing = PanelMotion.ease)),
                exit =
                  shrinkVertically(tween(PanelMotion.QUICK_MS, easing = PanelMotion.ease)) +
                    fadeOut(tween(PanelMotion.QUICK_MS, easing = PanelMotion.ease)),
              ) {
                Text(
                  stringResource(bodyRes),
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                )
              }
            }
          }
        }
      }
    }
}
