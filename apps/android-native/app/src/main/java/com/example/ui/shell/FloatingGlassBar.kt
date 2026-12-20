package com.example.ui.shell

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.MediaLowerSegment
import com.example.core.ShellTab
import com.example.ui.theme.LocalMeetingPanelColors
import kotlin.math.roundToInt

private data class TabSpec(val tab: ShellTab, val icon: ImageVector, val labelRes: Int)

private val TAB_SPECS =
  listOf(
    TabSpec(ShellTab.HOME, PanelIcons.Home, R.string.shell_tab_home),
    TabSpec(ShellTab.PARTS, PanelIcons.Parts, R.string.shell_tab_parts),
    TabSpec(ShellTab.MEDIA_LOWER, PanelIcons.Media, R.string.shell_tab_media_lower),
    TabSpec(ShellTab.MORE, PanelIcons.More, R.string.shell_tab_more),
  )

/**
 * Barra flutuante em pílula (sensação Meta/One UI) com os tokens e ícones
 * de traço do painel. Glass honesto no Android: superfície translúcida +
 * borda hairline + sombra; sem blur de fundo (Compose não tem backdrop
 * blur estável sem lib nova) e com opção "reduzir transparência" que
 * volta ao sólido. Indicador desliza com spring amortecido — sem bounce.
 * Rótulos sempre visíveis (operador voluntário), alvos ≥56dp de altura.
 */
@Composable
fun FloatingGlassBar(
  selected: ShellTab,
  reduceTransparency: Boolean,
  updateAvailable: Boolean,
  onSelect: (ShellTab) -> Unit,
  modifier: Modifier = Modifier,
) {
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val surface = MaterialTheme.colorScheme.surface
  // 0.94 = mesma opacidade da tabbar web (contraste AA sobre o conteúdo).
  val containerColor = if (reduceTransparency) surface else surface.copy(alpha = 0.94f)
  val selectedIndex = TAB_SPECS.indexOfFirst { it.tab == selected }.coerceAtLeast(0)
  val indicatorFraction by
    animateFloatAsState(
      targetValue = selectedIndex.toFloat(),
      animationSpec =
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
      label = "shellIndicator",
    )

  Surface(
    modifier = modifier.consumeTouches().testTag("shell_glass_bar"),
    shape = RoundedCornerShape(999.dp),
    color = containerColor,
    contentColor = MaterialTheme.colorScheme.onSurface,
    border = androidx.compose.foundation.BorderStroke(1.dp, ext.hairline),
    shadowElevation = 10.dp,
  ) {
    // Altura intrínseca com mínimo 64: fonte grande cresce a barra sem
    // cortar o rótulo nem expandir pra tela toda (fillMaxHeight interno).
    BoxWithConstraints(
      modifier =
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = 64.dp).padding(6.dp)
    ) {
      val tabWidth = maxWidth / TAB_SPECS.size
      // Indicador circular/pílula atrás do destino selecionado (teal-soft,
      // como a seleção do painel/remote).
      Box(
        modifier =
          Modifier
            .offset { IntOffset((tabWidth.toPx() * indicatorFraction).roundToInt(), 0) }
            .width(tabWidth)
            .fillMaxHeight()
            .clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.TopCenter,
      ) {
        // Régua de seleção do painel (inset 0 2px teal da tabbar web).
        Box(
          modifier =
            Modifier.padding(top = 2.dp).width(24.dp).height(2.dp)
              .clip(RoundedCornerShape(999.dp)).background(ext.tealAccent)
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth().fillMaxHeight().selectableGroup(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        TAB_SPECS.forEach { spec ->
          val isSelected = spec.tab == selected
          val label = stringResource(spec.labelRes)
          val badgeText =
            if (spec.tab == ShellTab.MORE && updateAvailable) {
              stringResource(R.string.shell_tab_more_update_cd)
            } else {
              label
            }
          Column(
            modifier =
              Modifier
                .weight(1f)
                .heightIn(min = 52.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(999.dp))
                .selectable(selected = isSelected, role = Role.Tab) {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  onSelect(spec.tab)
                }
                .semantics { contentDescription = badgeText }
                .testTag("shell_tab_${spec.tab.name.lowercase()}"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            Box(contentAlignment = Alignment.TopEnd) {
              Icon(
                imageVector = spec.icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint =
                  if (isSelected) ext.tealAccent else MaterialTheme.colorScheme.onSurfaceVariant,
              )
              if (spec.tab == ShellTab.MORE && updateAvailable) {
                Box(
                  modifier =
                    Modifier
                      .size(8.dp)
                      .clip(CircleShape)
                      .background(ext.ministry)
                      .border(1.5.dp, containerColor, CircleShape)
                )
              }
            }
            Text(
              text = label,
              fontSize = 12.sp,
              lineHeight = 14.sp,
              overflow = TextOverflow.Ellipsis,
              fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
              color =
                if (isSelected) ext.tealAccent else MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
            )
          }
        }
      }
    }
  }
}

/**
 * Segmento Mídias | Lower da aba Mídias/Lower (fase 2: troca a view do
 * /remote web sem recarregar; fase 3 vira telas nativas).
 */
@Composable
fun MediaLowerSegmented(
  selected: MediaLowerSegment,
  reduceTransparency: Boolean,
  onSelect: (MediaLowerSegment) -> Unit,
  modifier: Modifier = Modifier,
) {
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val surface = MaterialTheme.colorScheme.surface
  Surface(
    modifier = modifier.consumeTouches().testTag("media_lower_segmented"),
    shape = RoundedCornerShape(999.dp),
    color = if (reduceTransparency) surface else surface.copy(alpha = 0.94f),
    border = androidx.compose.foundation.BorderStroke(1.dp, ext.hairline),
    shadowElevation = 6.dp,
  ) {
    Row(modifier = Modifier.padding(4.dp).selectableGroup()) {
      listOf(
        MediaLowerSegment.MEDIA to R.string.shell_segment_media,
        MediaLowerSegment.LOWER to R.string.shell_segment_lower,
      ).forEach { (segment, labelRes) ->
        val isSelected = segment == selected
        Box(
          modifier =
            Modifier
              .clip(RoundedCornerShape(999.dp))
              .background(
                if (isSelected) MaterialTheme.colorScheme.primary
                else androidx.compose.ui.graphics.Color.Transparent
              )
              .heightIn(min = 48.dp)
              .selectable(selected = isSelected, role = Role.Tab) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSelect(segment)
              }
              .padding(horizontal = 18.dp, vertical = 10.dp)
              .testTag("segment_${segment.name.lowercase()}"),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color =
              if (isSelected) MaterialTheme.colorScheme.onPrimary
              else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}
