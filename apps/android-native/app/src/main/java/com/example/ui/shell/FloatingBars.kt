package com.example.ui.shell

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalMeetingPanelColors
import kotlin.math.roundToInt

/**
 * Barras flutuantes (bloco 7): anatomia Astryx (TopBar/TabBar, raio pill,
 * hairline, thumb de seleção) + sensação do app Muse (pílula glass
 * flutuando sobre o conteúdo, sem barra opaca colada na borda) + voltar
 * redondo flutuante estilo Instagram. Glass honesto: superfície
 * translúcida + hairline + sombra (sem blur de fundo, que o Compose não
 * tem estável sem lib nova); "reduzir transparência" volta ao sólido.
 * Paleta viva do painel preservada; alvos ≥48dp; TalkBack com papel.
 */
@Composable
private fun glassColor(reduceTransparency: Boolean): Color {
  val surface = MaterialTheme.colorScheme.surface
  return if (reduceTransparency) surface else surface.copy(alpha = 0.92f)
}

/** Voltar redondo flutuante (Instagram): círculo glass de 48dp. */
@Composable
fun FloatingBackButton(
  onClick: () -> Unit,
  contentDescription: String,
  modifier: Modifier = Modifier,
  reduceTransparency: Boolean = false,
  onDark: Boolean = false,
) {
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  Surface(
    modifier =
      modifier
        .size(48.dp)
        .clip(CircleShape)
        .selectable(selected = false, role = Role.Button) {
          haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onClick()
        }
        .semantics { this.contentDescription = contentDescription }
        .testTag("floating_back"),
    shape = CircleShape,
    color = if (onDark) Color(0xCC171A1B) else glassColor(reduceTransparency),
    contentColor = if (onDark) Color(0xFFF4F1EA) else MaterialTheme.colorScheme.onSurface,
    border = BorderStroke(1.dp, if (onDark) Color(0xFF485150) else ext.hairline),
    shadowElevation = 6.dp,
  ) {
    Box(contentAlignment = Alignment.Center) {
      Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(22.dp))
    }
  }
}

/**
 * Top bar transparente/flutuante: sem fundo de barra; voltar redondo +
 * pílula glass com título/subtítulo (+ trailing opcional, ex. selo vivo).
 */
@Composable
fun FloatingTopBar(
  title: String,
  subtitle: String,
  modifier: Modifier = Modifier,
  onBack: (() -> Unit)? = null,
  backContentDescription: String? = null,
  reduceTransparency: Boolean = false,
  titleColor: Color = Color.Unspecified,
  trailing: @Composable (() -> Unit)? = null,
) {
  val ext = LocalMeetingPanelColors.current
  Row(
    modifier.fillMaxWidth().testTag("floating_top_bar"),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (onBack != null) {
      FloatingBackButton(
        onBack,
        backContentDescription
          ?: androidx.compose.ui.res.stringResource(com.example.R.string.nav_back_cd),
        reduceTransparency = reduceTransparency,
      )
    }
    Surface(
      modifier = Modifier.weight(1f),
      shape = RoundedCornerShape(999.dp),
      color = glassColor(reduceTransparency),
      border = BorderStroke(1.dp, ext.hairline),
      shadowElevation = 6.dp,
    ) {
      Row(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Column(Modifier.weight(1f)) {
          Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = if (titleColor == Color.Unspecified) MaterialTheme.colorScheme.onSurface else titleColor,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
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
        trailing?.invoke()
      }
    }
  }
}

data class FloatingTabItem(val label: String, val icon: ImageVector)

/**
 * Bottom bar pílula flutuante glass com thumb animado (spring sem bounce,
 * régua teal do painel no topo do thumb). Rótulos sempre visíveis.
 */
@Composable
fun FloatingTabBar(
  items: List<FloatingTabItem>,
  selectedIndex: Int,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier,
  reduceTransparency: Boolean = false,
) {
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val thumbFraction by
    animateFloatAsState(
      targetValue = selectedIndex.coerceIn(0, items.lastIndex).toFloat(),
      animationSpec =
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
      label = "floatingThumb",
    )
  Surface(
    modifier = modifier.testTag("floating_tab_bar"),
    shape = RoundedCornerShape(999.dp),
    color = glassColor(reduceTransparency),
    contentColor = MaterialTheme.colorScheme.onSurface,
    border = BorderStroke(1.dp, ext.hairline),
    shadowElevation = 12.dp,
  ) {
    BoxWithConstraints(
      Modifier.fillMaxWidth().height(64.dp).padding(6.dp)
    ) {
      val tabWidth = maxWidth / items.size
      Box(
        Modifier
          .offset { IntOffset((tabWidth.toPx() * thumbFraction).roundToInt(), 0) }
          .width(tabWidth)
          .fillMaxHeight()
          .clip(RoundedCornerShape(999.dp))
          .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.TopCenter,
      ) {
        Box(
          Modifier.padding(top = 2.dp).width(24.dp).height(2.dp)
            .clip(RoundedCornerShape(999.dp)).background(ext.tealAccent)
        )
      }
      Row(
        Modifier.fillMaxWidth().fillMaxHeight().selectableGroup(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        items.forEachIndexed { index, item ->
          val selected = index == selectedIndex
          Column(
            Modifier
              .weight(1f)
              .heightIn(min = 52.dp)
              .fillMaxHeight()
              .clip(RoundedCornerShape(999.dp))
              .selectable(selected = selected, role = Role.Tab) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSelect(index)
              }
              .semantics { contentDescription = item.label }
              .testTag("floating_tab_$index"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            Icon(
              item.icon, contentDescription = null, modifier = Modifier.size(22.dp),
              tint = if (selected) ext.tealAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              item.label, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
              color = if (selected) ext.tealAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

/** Rail de tablet: mesma pílula glass, vertical, thumb deslizando. */
@Composable
fun FloatingRail(
  items: List<FloatingTabItem>,
  selectedIndex: Int,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier,
  reduceTransparency: Boolean = false,
) {
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val thumbFraction by
    animateFloatAsState(
      targetValue = selectedIndex.coerceIn(0, items.lastIndex).toFloat(),
      animationSpec =
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
      label = "floatingRailThumb",
    )
  Surface(
    modifier = modifier.testTag("floating_rail"),
    shape = RoundedCornerShape(999.dp),
    color = glassColor(reduceTransparency),
    contentColor = MaterialTheme.colorScheme.onSurface,
    border = BorderStroke(1.dp, ext.hairline),
    shadowElevation = 12.dp,
  ) {
    Box(Modifier.width(76.dp).padding(6.dp)) {
      val itemHeight = 64.dp
      Box(
        Modifier
          .offset { IntOffset(0, (itemHeight.toPx() * thumbFraction).roundToInt()) }
          .fillMaxWidth()
          .height(itemHeight)
          .clip(RoundedCornerShape(999.dp))
          .background(MaterialTheme.colorScheme.primaryContainer),
      )
      Column(Modifier.selectableGroup()) {
        items.forEachIndexed { index, item ->
          val selected = index == selectedIndex
          Column(
            Modifier
              .fillMaxWidth()
              .height(itemHeight)
              .clip(RoundedCornerShape(999.dp))
              .selectable(selected = selected, role = Role.Tab) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSelect(index)
              }
              .semantics { contentDescription = item.label }
              .testTag("floating_rail_$index"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            Icon(
              item.icon, contentDescription = null, modifier = Modifier.size(22.dp),
              tint = if (selected) ext.tealAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              item.label, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
              color = if (selected) ext.tealAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}
