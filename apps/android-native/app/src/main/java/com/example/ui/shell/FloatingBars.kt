package com.example.ui.shell

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.ui.theme.GlassHighlightDark
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.OnOverlayLight
import com.example.ui.theme.OverlayBorderDark
import com.example.ui.theme.OverlayScrimDark
import com.example.ui.theme.ensureContrast
import kotlin.math.roundToInt

/**
 * Sistema unificado de barras flutuantes glass (HIG Liquid Glass × Astryx × One UI):
 * - Borda dupla sutil: hairline externa + reflexo especular vertical suave no topo.
 * - Altura intrínseca (nunca fixa): cresce sob fonte grande (1,3×+) sem cortar rótulos.
 * - TalkBack natural: Role.Tab + estado selecionado + rótulo mesclado.
 */
/** Alpha ÚNICO do glass: nav superior, inferior, rail, No ar/miniplayer
 * e barra de ações das Partes com a MESMA transparência. */
// Bloco 19: 0,88 (era 0,80) — conteudo atras ainda aparece, mas o
// texto das barras/botoes flutuantes le sem fantasma sobre a lista;
// borda/sombra/texto forte mantem leitura sem virar solido.
internal const val GLASS_ALPHA = 0.88f

/**
 * Alpha glass do sistema p/ qualquer cor (não só surface):
 * reduzir transparência = opaco; fonte grande = 0,93; senão 0,88.
 * Botões flutuantes coloridos (Exibir/Desfazer) usam isto em vez
 * de alpha fixo que ignorava a preferência/fonte.
 */
@Composable
internal fun glassAlpha(reduceTransparency: Boolean): Float =
  when {
    reduceTransparency -> 1f
    LocalDensity.current.fontScale > 1.3f -> 0.93f
    else -> GLASS_ALPHA
  }

@Composable
internal fun glassSurfaceColor(reduceTransparency: Boolean): Color {
  val surface = MaterialTheme.colorScheme.surface
  val ext = LocalMeetingPanelColors.current
  // Transparência DE VERDADE (antes 0,96 = retângulo/pílula sólida mesmo
  // com "reduzir transparência" desligado). As barras flutuam SOBRE o
  // conteúdo (overlay), então o conteúdo aparece atrás; texto segue AA
  // porque a superfície clara/escura domina o fundo atrás (sem blur).
  // Fonte grande: texto atrás é gigante e o fantasma volta mesmo a
  // 0,93 (prints bloco 16 fonte 2×) — sobe p/ quase sólido só aí.
  return surface.copy(alpha = glassAlpha(reduceTransparency))
}

@Composable
internal fun glassBorder(onDark: Boolean = false): BorderStroke {
  val ext = LocalMeetingPanelColors.current
  val base = if (onDark) OverlayBorderDark else ext.hairline
  val top = if (onDark) GlassHighlightDark else ext.glassHighlight
  // Brush novo a cada recomposição invalidava o desenho da borda das
  // barras; só recria quando as cores do tema mudam de verdade.
  return androidx.compose.runtime.remember(top, base) {
    BorderStroke(
      width = 1.dp,
      brush = Brush.verticalGradient(listOf(top, base.copy(alpha = 0.9f))),
    )
  }
}

/**
 * Respiro inferior da PÍLULA/barra flutuante acima da navegação do
 * sistema (padrão Instagram, bloco 36 — prints do Andrey: a pílula
 * do bloco 35 subiu demais nos dois modos).
 *
 * O erro do bloco 35 era somar `mandatorySystemGestures`: essa é a
 * área onde o gesto do sistema vence o toque, bem MAIOR que a
 * barrinha de gesto visível. Vale só o inset VISÍVEL
 * (`navigationBars`). Críticos bloco 36: a fórmula anterior tinha
 * teto de 26dp no gesto — com inset de 31dp a pílula ficava ABAIXO
 * do topo da nav (sobreposta) e saltava p/ 38dp aos 32dp. Agora:
 * - nunca menos que `navBottom + folga` (piso gesto nav+2, botões
 *   nav+4..6 mesmo com minGap=0);
 * - folga interpola entre gesto (2..4dp) e 3 botões (4..6dp) na
 *   faixa 24..32dp: contínua, sem salto 31→32;
 * - inset zerado mantém piso de 12dp (acima da barrinha).
 * Rodapé de CONTEÚDO (scroll) usa [contentNavBottomPadding]: lá a
 * folga pedida vale inteira, sem o teto de pílula.
 */
internal fun systemNavBottomPaddingDp(navBottom: Dp, minGap: Dp): Dp {
  val gestureGap = minGap.coerceIn(2.dp, 4.dp)
  val buttonsGap = minGap.coerceIn(4.dp, 6.dp)
  val gap =
    when {
      navBottom <= 24.dp -> gestureGap
      navBottom >= 32.dp -> buttonsGap
      else -> {
        val fraction = (navBottom - 24.dp) / 8.dp
        gestureGap + (buttonsGap - gestureGap) * fraction
      }
    }
  return (navBottom + gap).coerceAtLeast(12.dp)
}

/** Rodapé de conteúdo rolável: inset visível + folga pedida inteira
 *  (sem teto de pílula) — separado de [systemNavBottomPaddingDp]. */
internal fun contentNavBottomPaddingDp(navBottom: Dp, minGap: Dp): Dp =
  navBottom + minGap.coerceAtLeast(0.dp)

@Composable
internal fun systemNavBottomPadding(minGap: Dp = 10.dp): Dp {
  val density = LocalDensity.current
  val navBottom = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
  return systemNavBottomPaddingDp(navBottom, minGap)
}

@Composable
internal fun contentNavBottomPadding(minGap: Dp = 16.dp): Dp {
  val density = LocalDensity.current
  val navBottom = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
  return contentNavBottomPaddingDp(navBottom, minGap)
}

/** Altura da status bar (0 em tela cheia/sem barra). */
@Composable
internal fun statusBarTopInset(): Dp {
  val density = LocalDensity.current
  return with(density) { WindowInsets.statusBars.getTop(density).toDp() }
}

/**
 * Véu glass da status bar (padrão YouTube, bloco 36): a barra do
 * sistema é transparente e o conteúdo ROLA ATRÁS dela; este
 * gradiente curto (papel do tema) só garante os ícones legíveis
 * sobre qualquer conteúdo — sem o fundo sólido fixo que cada tela
 * punha atrás da barra. Crítico design bloco 36: alpha forte NA
 * faixa da barra (0,82→0,68) e fade curto só ABAIXO dela (8dp,
 * termina onde a pílula do topo começa) — o véu anterior (0,55→
 * 0,30 + 18dp) lavava a pílula e ainda deixava ícone fraco sobre
 * conteúdo claro/escuro. Sem pointerInput: toque atravessa.
 * QR/preview em tela cheia são janela própria e não recebem isto.
 */
@Composable
internal fun StatusBarGlassScrim(modifier: Modifier = Modifier) {
  val top = statusBarTopInset()
  if (top <= 0.dp) return
  val paper = MaterialTheme.colorScheme.background
  val fade = 8.dp
  Box(
    modifier
      .fillMaxWidth()
      .height(top + fade)
      .background(
        Brush.verticalGradient(
          0f to paper.copy(alpha = 0.82f),
          top.value / (top + fade).value to paper.copy(alpha = 0.68f),
          1f to paper.copy(alpha = 0f),
        )
      )
      .testTag("status_bar_glass_scrim")
  )
}

/**
 * Voltar redondo flutuante (HIG / Instagram): círculo glass de 48dp.
 * Com [fillHeight] (top bar, bloco 29) o diâmetro acompanha a altura
 * da pílula vizinha — mesma altura topo/base, inclusive em fonte
 * grande, quando a pílula cresce e o círculo cresce junto.
 */
@Composable
fun FloatingBackButton(
  onClick: () -> Unit,
  contentDescription: String,
  modifier: Modifier = Modifier,
  reduceTransparency: Boolean = false,
  onDark: Boolean = false,
  fillHeight: Boolean = false,
) {
  val haptics = LocalHapticFeedback.current
  Surface(
    modifier =
      modifier
        .then(
          if (fillHeight) Modifier.fillMaxHeight().heightIn(min = 48.dp).aspectRatio(1f)
          else Modifier.size(48.dp)
        )
        .clip(CircleShape)
        .selectable(selected = false, role = Role.Button) {
          haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onClick()
        }
        .semantics { this.contentDescription = contentDescription }
        .testTag("floating_back"),
    shape = CircleShape,
    color = if (onDark) OverlayScrimDark else glassSurfaceColor(reduceTransparency),
    contentColor = if (onDark) OnOverlayLight else MaterialTheme.colorScheme.onSurface,
    border = glassBorder(onDark = onDark),
    shadowElevation = 4.dp,
  ) {
    Box(contentAlignment = Alignment.Center) {
      Icon(
        Icons.AutoMirrored.Rounded.ArrowBack,
        contentDescription = null,
        modifier = Modifier.size(21.dp),
      )
    }
  }
}

/**
 * Top bar flutuante: voltar redondo + pílula glass com título/subtítulo e slot
 * opcional de ação à direita.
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
  Row(
    // Altura intrínseca da pílula manda na linha; o círculo voltar
    // estica até ela (mesma altura topo/base, bloco 29).
    modifier.fillMaxWidth().height(IntrinsicSize.Min).testTag("floating_top_bar"),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (onBack != null) {
      FloatingBackButton(
        onBack,
        backContentDescription ?: stringResource(R.string.nav_back_cd),
        reduceTransparency = reduceTransparency,
        fillHeight = true,
      )
    }
    Surface(
      // Pílula rente ao texto (não retângulo esticado): cresce só
      // até o conteúdo, teto na largura disponível.
      modifier = Modifier.weight(1f, fill = false).fillMaxHeight().testTag("floating_top_pill"),
      shape = RoundedCornerShape(999.dp),
      color = glassSurfaceColor(reduceTransparency),
      border = glassBorder(),
      shadowElevation = 4.dp,
    ) {
      Row(
        Modifier.padding(horizontal = 16.dp, vertical = 5.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Column(Modifier.weight(1f)) {
          Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color =
              if (titleColor == Color.Unspecified) MaterialTheme.colorScheme.onSurface
              else titleColor,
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

data class FloatingTabItem(
  val label: String,
  val icon: ImageVector,
  val showBadge: Boolean = false,
  val accessibilityOverride: String? = null,
  val testTag: String? = null,
)

/**
 * Bottom bar pílula flutuante glass unificada com thumb cápsula animado sem
 * bounce e altura intrínseca (nunca corta rótulos em fonte grande).
 */
@Composable
fun FloatingTabBar(
  items: List<FloatingTabItem>,
  selectedIndex: Int,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier,
  reduceTransparency: Boolean = false,
  barTestTag: String = "floating_tab_bar",
) {
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val solidSurface = MaterialTheme.colorScheme.surface
  val containerColor = glassSurfaceColor(reduceTransparency)
  val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
  val thumbFg =
    androidx.compose.runtime.remember(ext.tealAccent, solidSurface) {
      ensureContrast(ext.tealAccent, solidSurface, 4.5f)
    }
  val idleFg =
    androidx.compose.runtime.remember(onSurfaceVariant, solidSurface) {
      ensureContrast(onSurfaceVariant, solidSurface, 4.5f)
    }
  val thumbFraction by
    animateFloatAsState(
      targetValue = selectedIndex.coerceIn(0, items.lastIndex.coerceAtLeast(0)).toFloat(),
      animationSpec =
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
      label = "floatingThumb",
    )
  Surface(
    modifier = modifier.testTag(barTestTag),
    shape = RoundedCornerShape(999.dp),
    color = containerColor,
    contentColor = MaterialTheme.colorScheme.onSurface,
    border = glassBorder(),
    shadowElevation = 4.dp,
  ) {
    BoxWithConstraints(
      Modifier.fillMaxWidth().padding(5.dp)
    ) {
      val tabWidth = maxWidth / items.size.coerceAtLeast(1)
      Box(Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Box(Modifier.matchParentSize()) {
          Box(
            Modifier
              .offset { IntOffset((tabWidth.toPx() * thumbFraction).roundToInt(), 0) }
              .width(tabWidth)
              .fillMaxHeight()
              .clip(RoundedCornerShape(999.dp)),
          ) {
            // Sem caixa sólida atrás do texto (padrão Instagram/
            // YouTube): selecionado = cor forte + negrito + traço.
            Box(
              Modifier
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .height(2.5.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(ext.tealAccent)
            )
          }
        }
        Row(
          Modifier.fillMaxWidth().selectableGroup(),
          horizontalArrangement = Arrangement.SpaceEvenly,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          items.forEachIndexed { index, item ->
            val selected = index == selectedIndex
            // Fonte ≥1,5×: rótulo em 1 linha vira "Rot…/Míd…" ilegível
            // (320dp então nem se fala). Ícone maior + nome só no
            // TalkBack, como navs nativas em fonte de acessibilidade.
            val iconOnly = LocalDensity.current.fontScale >= 1.5f
            val a11yMod =
              if (item.accessibilityOverride != null || iconOnly) {
                Modifier.semantics(mergeDescendants = true) {
                  contentDescription = item.accessibilityOverride ?: item.label
                }
              } else {
                Modifier.semantics(mergeDescendants = true) {}
              }
            Column(
              Modifier
                .weight(1f)
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(999.dp))
                .selectable(selected = selected, role = Role.Tab) {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  onSelect(index)
                }
                .then(a11yMod)
                .padding(vertical = 4.dp, horizontal = 2.dp)
                .testTag(item.testTag ?: "floating_tab_$index"),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.Center,
            ) {
            Box(contentAlignment = Alignment.TopEnd) {
              Icon(
                item.icon,
                contentDescription = null,
                modifier = Modifier.size(if (iconOnly) 26.dp else 22.dp),
                tint = if (selected) thumbFg else idleFg,
              )
              if (item.showBadge) {
                Box(
                  Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(ext.ministry)
                    .border(1.5.dp, containerColor, CircleShape)
                )
              }
            }
            if (!iconOnly) {
              Text(
                item.label,
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) thumbFg else idleFg,
              )
            }
          }
        }
      }
      }
    }
  }
}

/** Rail vertical de tablet: mesma pílula glass com thumb animado verticalmente. */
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
  val solidSurface = MaterialTheme.colorScheme.surface
  val containerColor = glassSurfaceColor(reduceTransparency)
  val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
  val thumbFg =
    androidx.compose.runtime.remember(ext.tealAccent, solidSurface) {
      ensureContrast(ext.tealAccent, solidSurface, 4.5f)
    }
  val idleFg =
    androidx.compose.runtime.remember(onSurfaceVariant, solidSurface) {
      ensureContrast(onSurfaceVariant, solidSurface, 4.5f)
    }
  val thumbFraction by
    animateFloatAsState(
      targetValue = selectedIndex.coerceIn(0, items.lastIndex.coerceAtLeast(0)).toFloat(),
      animationSpec =
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
      label = "floatingRailThumb",
    )
  Surface(
    modifier = modifier.testTag("floating_rail"),
    shape = RoundedCornerShape(32.dp),
    color = containerColor,
    contentColor = MaterialTheme.colorScheme.onSurface,
    border = glassBorder(),
    shadowElevation = 4.dp,
  ) {
    BoxWithConstraints(Modifier.width(80.dp).padding(6.dp)) {
      // Paisagem baixa: item encolhe p/ caber (5x64 estourava 360dp).
      val itemHeight = minOf(64.dp, ((maxHeight - 12.dp) / items.size.coerceAtLeast(1)).coerceAtLeast(48.dp))
      Box(
        Modifier
          .offset { IntOffset(0, (itemHeight.toPx() * thumbFraction).roundToInt()) }
          .fillMaxWidth()
          .height(itemHeight)
          .clip(RoundedCornerShape(24.dp)),
      ) {
        Box(
          Modifier
            .align(Alignment.CenterStart)
            .padding(vertical = 16.dp)
            .width(2.5.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(999.dp))
            .background(ext.tealAccent)
        )
      }
      Column(Modifier.selectableGroup()) {
        items.forEachIndexed { index, item ->
          val selected = index == selectedIndex
          val a11yMod =
            if (item.accessibilityOverride != null) {
              Modifier.semantics(mergeDescendants = true) {
                contentDescription = item.accessibilityOverride
              }
            } else {
              Modifier.semantics(mergeDescendants = true) {}
            }
          Box(
            Modifier
              .fillMaxWidth()
              .height(itemHeight)
              .clip(RoundedCornerShape(24.dp))
              .selectable(selected = selected, role = Role.Tab) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSelect(index)
              }
              .then(a11yMod)
              .padding(vertical = 8.dp, horizontal = 4.dp)
              .testTag(item.testTag ?: "floating_rail_$index"),
            contentAlignment = Alignment.Center,
          ) {
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.Center,
            ) {
              Box(contentAlignment = Alignment.TopEnd) {
                Icon(
                  item.icon,
                  contentDescription = null,
                  modifier = Modifier.size(22.dp),
                  tint = if (selected) thumbFg else idleFg,
                )
                if (item.showBadge) {
                  Box(
                    Modifier
                      .size(8.dp)
                      .clip(CircleShape)
                      .background(ext.ministry)
                      .border(1.5.dp, containerColor, CircleShape)
                  )
                }
              }
              Text(
                item.label,
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) thumbFg else idleFg,
              )
            }
          }
        }
      }
    }
  }
}

/**
 * Controle segmentado 1:1 com `mobile-kit.css` (`.theme-seg`): trilho `surfaceSoft`,
 * borda `hairline`, indicador deslizante `surface` com borda `tealAccent` e elevação
 * sutil. Usa `matchParentSize()` para não desalinhar com fonte grande.
 */
@Composable
fun PanelSegmentedControl(
  labels: List<String>,
  selectedIndex: Int,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier,
  itemTestTags: List<String> = emptyList(),
  cornerRadius: androidx.compose.ui.unit.Dp = 12.dp,
  enabled: Boolean = true,
) {
  if (labels.isEmpty()) return
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val safeIndex = selectedIndex.coerceIn(0, labels.lastIndex)
  val thumbFraction by
    animateFloatAsState(
      targetValue = safeIndex.toFloat(),
      animationSpec =
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
      label = "segmentedThumb",
    )
  val innerRadius = (cornerRadius - 3.dp).coerceAtLeast(6.dp)
  val activeBg = MaterialTheme.colorScheme.surface
  val onSurface = MaterialTheme.colorScheme.onSurface
  val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
  val activeFg =
    androidx.compose.runtime.remember(onSurface, activeBg) {
      ensureContrast(onSurface, activeBg, 4.5f)
    }
  val idleFg =
    androidx.compose.runtime.remember(onSurfaceVariant, ext.surfaceSoft) {
      ensureContrast(onSurfaceVariant, ext.surfaceSoft, 4.5f)
    }
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(cornerRadius),
    color = if (enabled) ext.surfaceSoft else ext.surfaceSoft.copy(alpha = 0.6f),
    border = BorderStroke(1.dp, ext.hairline),
  ) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(4.dp)) {
      val segmentWidth = maxWidth / labels.size
      Box(Modifier.fillMaxWidth()) {
        Box(Modifier.matchParentSize().zIndex(0f)) {
          Box(
            modifier = Modifier
              .offset { IntOffset((segmentWidth.toPx() * thumbFraction).roundToInt(), 0) }
              .width(segmentWidth)
              .fillMaxHeight()
              .clip(RoundedCornerShape(innerRadius))
              .background(if (enabled) activeBg else activeBg.copy(alpha = 0.7f))
              .border(
                1.dp,
                if (enabled) ext.tealAccent else ext.hairline,
                RoundedCornerShape(innerRadius),
              ),
          )
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).zIndex(1f).selectableGroup()) {
          labels.forEachIndexed { index, label ->
            val selected = index == safeIndex
            val tag = itemTestTags.getOrNull(index)
            val labelColor =
              when {
                !enabled -> (if (selected) activeFg else idleFg).copy(alpha = 0.55f)
                selected -> activeFg
                else -> idleFg
              }
            Box(
              modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(innerRadius))
                .selectable(selected = selected, enabled = enabled, role = Role.Tab) {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  onSelect(index)
                }
                .padding(horizontal = 8.dp, vertical = 10.dp)
                .then(if (tag != null) Modifier.testTag(tag) else Modifier),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = label,
                style =
                  if (labels.size >= 3) MaterialTheme.typography.labelMedium
                  else MaterialTheme.typography.labelLarge,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = labelColor,
              )
            }
          }
        }
      }
    }
  }
}
