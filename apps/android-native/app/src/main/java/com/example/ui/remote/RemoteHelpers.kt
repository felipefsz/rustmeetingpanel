package com.example.ui.remote

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.example.ui.shell.glassBorder
import com.example.ui.shell.glassAlpha
import com.example.ui.shell.glassSurfaceColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.GuidedTimerStart
import com.example.core.closingCommentsUnlocked
import com.example.core.displaySongs
import com.example.core.RemoteState
import com.example.core.guidedTimerStart
import com.example.core.meetingTimeToday
import com.example.core.nextCueTarget
import com.example.core.stopwatchSeconds
import com.example.core.timerRemainingSeconds
import com.example.ui.LocalizedSheetContent
import com.example.ui.str
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.MeetingPanelColors
import com.example.ui.theme.PanelMotion
import com.example.ui.theme.PanelRadius
import com.example.ui.theme.bestOnColor
import com.example.ui.theme.ensureContrast
import kotlin.math.abs
import kotlinx.coroutines.delay
import org.json.JSONObject

internal val Ease = PanelMotion.ease
internal const val QUICK = PanelMotion.QUICK_MS
internal const val STANDARD = PanelMotion.STANDARD_MS

internal typealias Poster = (String, JSONObject, String?) -> Unit

/**
 * Entrada das barras de ação flutuantes (Exibir Mídias/Partes) ao
 * trocar de guia: fade + slide curto de 150 ms, tween Ease sem
 * bounce. TransitionState nasce fechado p/ a animação rodar já na
 * primeira composição da guia (AnimatedVisibility(visible=true) não
 * anima a entrada inicial). Custo: só transform/alpha, sem blur —
 * celular simples roda igual, sem capar qualidade.
 */
@Composable
internal fun FloatingActionBarEntrance(content: @Composable () -> Unit) {
  val state = remember { MutableTransitionState(false).apply { targetState = true } }
  AnimatedVisibility(
    visibleState = state,
    enter = fadeIn(tween(QUICK, easing = Ease)) +
      slideInVertically(tween(QUICK, easing = Ease)) { it / 2 },
    exit = fadeOut(tween(QUICK, easing = Ease)) +
      slideOutVertically(tween(QUICK, easing = Ease)) { it / 2 },
  ) { content() }
}

internal enum class NativeTab(@StringRes val labelRes: Int, val icon: ImageVector) {
  HOME(R.string.shell_tab_home, Icons.Rounded.Home),
  TIMELINE(R.string.tab_timeline, Icons.Rounded.Timeline),
  MEDIA(R.string.shell_segment_media, Icons.Rounded.Image),
  PARTS(R.string.shell_tab_parts, Icons.AutoMirrored.Rounded.List),
  MORE(R.string.shell_tab_more, Icons.Rounded.MoreHoriz),
}

internal fun sectionColor(key: String, ext: MeetingPanelColors): Color =
  when {
    key.contains("minist", true) || key.contains("ministry", true) -> ext.ministry
    key.contains("life", true) || key.contains("vida", true) || key.contains("living", true) -> ext.wine
    key.contains("song", true) || key.contains("cantico", true) || key.contains("cântico", true) -> ext.ministry
    else -> ext.treasures
  }

internal fun songLabel(context: Context, number: Int, title: String): String {
  val clean = title.replace(Regex("^Cântico\\s+$number\\.?\\s*"), "").trim()
  return if (clean.isBlank()) context.str(R.string.song_label_plain, number)
  else context.str(R.string.song_label_titled, number, clean)
}

internal fun phaseLabel(context: Context, phase: String): String =
  when (phase) {
    "running" -> context.str(R.string.phase_running)
    "waiting" -> context.str(R.string.phase_waiting)
    "complete" -> context.str(R.string.phase_complete)
    "idle" -> context.str(R.string.phase_idle)
    "media" -> context.str(R.string.phase_media)
    "ready" -> context.str(R.string.phase_ready)
    "paused" -> context.str(R.string.phase_paused)
    else -> phase
  }

internal fun hexColor(hex: String, fallback: Color): Color =
  runCatching { Color(android.graphics.Color.parseColor(hex.trim())) }.getOrDefault(fallback)

internal fun blend(c: Color, target: Color, amount: Float): Color = Color(
  red = c.red + (target.red - c.red) * amount,
  green = c.green + (target.green - c.green) * amount,
  blue = c.blue + (target.blue - c.blue) * amount,
)

/** Igual mediaOnAir() do remote web: URL residual após ocultar não é no ar. */
internal fun mediaOnAir(s: RemoteState): Boolean {
  val ov = s.overlay
  return ov.visible && (ov.mode == "video" || ov.mode == "image") &&
    ov.video.url.isNotBlank() && ov.video.sessionId.isNotBlank() &&
    ov.video.status !in setOf("idle", "ended", "error")
}

internal fun fmt(sec: Int): String {
  val s = abs(sec)
  return "%d:%02d".format(s / 60, s % 60)
}

internal fun JSONObject.putAll(vararg pairs: Pair<String, Any?>): JSONObject {
  pairs.forEach { (k, v) -> if (v != null) put(k, v) }
  return this
}

internal fun sceneBody(kind: String, partId: String? = null, coverDisplay: String? = null) =
  JSONObject().putAll("action" to kind, "partId" to partId, "coverDisplay" to coverDisplay)

internal fun onAirSummary(context: Context, s: RemoteState): String {
  val ov = s.overlay
  return when {
    mediaOnAir(s) -> ov.video.title.ifBlank { context.str(R.string.phase_media) }
    !ov.visible -> context.str(R.string.seal_nothing_on_air)
    ov.mode == "cover" ->
      when (ov.coverDisplay) {
        "yeartext" -> context.str(R.string.home_yeartext)
        "cover" -> context.str(R.string.home_cover)
        else -> context.str(R.string.home_cover_yeartext)
      }
    ov.mode == "part" ->
      s.meeting?.program?.firstOrNull { it.id == ov.activePartId }?.title
        ?: context.str(R.string.part_on_air_plain)
    ov.mode == "timer" -> context.str(R.string.home_timer)
    ov.mode == "qr" -> context.str(R.string.home_qr)
    ov.activeSpeakerIndices.isNotEmpty() -> context.str(R.string.lt_single_on_air)
    else -> ov.resourceTitle.ifBlank { context.str(R.string.seal_on_air) }
  }
}

/** Selo 1:1 com `/remote` (`.seal`): pílula `surface`, borda `hairline`, ponto colorido com halo. */
@Composable
internal fun Seal(label: String, active: Boolean) {
  val ext = LocalMeetingPanelColors.current
  val dotColor by animateColorAsState(
    if (active) ext.online else ext.wine,
    tween(QUICK, easing = Ease),
    label = "sealDot",
  )
  val borderColor by animateColorAsState(
    if (active) ext.hairline else ext.wine.copy(alpha = 0.45f),
    tween(QUICK, easing = Ease),
    label = "sealBorder",
  )
  val fg = if (active) ext.tealAccent else ext.wine
  val stateWord =
    stringResource(if (active) R.string.seal_active_cd else R.string.seal_inactive_cd)
  Surface(
    shape = RoundedCornerShape(PanelRadius.pill),
    color = if (active) MaterialTheme.colorScheme.surface else ext.wineSoft,
    contentColor = fg,
    border = BorderStroke(1.dp, borderColor),
    shadowElevation = 0.dp,
    modifier = Modifier.semantics(mergeDescendants = true) {
      contentDescription = "$label, $stateWord"
    },
  ) {
    Row(
      Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Box(
        modifier = Modifier
          .size(12.dp)
          .clip(CircleShape)
          .background(dotColor.copy(alpha = 0.22f)),
        contentAlignment = Alignment.Center,
      ) {
        Box(
          Modifier
            .size(7.dp)
            .clip(CircleShape)
            .background(dotColor)
        )
      }
      Text(
        label,
        fontSize = 12.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Bold,
        color = fg,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
internal fun SectionTitle(text: String) {
  val ext = LocalMeetingPanelColors.current
  Row(
    Modifier.padding(top = 14.dp, bottom = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Box(
      Modifier.width(18.dp).height(3.dp).clip(RoundedCornerShape(PanelRadius.pill))
        .background(ext.tealAccent)
    )
    Text(
      text.uppercase(),
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.Bold,
      letterSpacing = 0.8.sp,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
internal fun PrimaryAction(label: String, sub: String, enabled: Boolean, onClick: () -> Unit) {
  val haptics = LocalHapticFeedback.current
  androidx.compose.material3.Button(
    onClick = {
      haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
      onClick()
    },
    enabled = enabled,
    shape = RoundedCornerShape(PanelRadius.button),
    elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp, pressedElevation = 0.dp),
    modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).testTag("primary_guided_action"),
  ) {
    Column(Modifier.weight(1f)) {
      Text(
        label,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        // Fonte grande/320dp: ação principal nunca truncada em 1 linha.
        maxLines = if (LocalDensity.current.fontScale > 1.3f) 2 else 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (sub.isNotBlank()) {
        Text(
          sub,
          style = MaterialTheme.typography.bodySmall,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    Spacer(Modifier.width(8.dp))
    Icon(Icons.Rounded.PlayArrow, null)
  }
}

/**
 * Barra "No ar" persistente na zona do polegar (acima da barra flutuante de abas):
 * - Exibe estado ao vivo com pulso sutil, item/mídia ativa e tempo tabular (`tnum`).
 * - Ações rápidas com 1 toque para Operar: Pausar/Retomar timer/vídeo e Ocultar.
 * - Botão Desfazer integrado com contraste AA sempre que houver etapa reversível.
 * - No papel Só ver, mostra apenas acompanhamento seguro sem botões que falham.
 */
@Composable
internal fun PersistentNoAirBar(
  state: RemoteState,
  canOperate: Boolean,
  clock: LiveClock,
  canUndo: Boolean,
  reduceTransparency: Boolean,
  onTogglePause: () -> Unit,
  onHideLive: () -> Unit,
  onUndo: () -> Unit,
  modifier: Modifier = Modifier,
  // Revisão de cada ação reversível: reinicia a janela de 4 s da
  // bolha expandida mesmo se canUndo já estava true.
  undoKey: Int = 0,
  // Nome da ação reversível (ex.: "Parte X no ar"): a bolha
  // expandida diz o que o Desfazer desfaz, sem repetir o resumo.
  undoLabel: String = "",
  // Prévia aproximada do overlay (bloco 41): miniatura na barra +
  // maximizada. post nulo/só-ver = sem ações ao vivo na prévia.
  host: String = "",
  yearText: String = "",
  onOpenControl: () -> Unit = {},
  post: Poster? = null,
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val hasMedia = mediaOnAir(state)
  val isLive = state.overlay.visible || hasMedia || state.overlay.activeSpeakerIndices.isNotEmpty()
  val summary = onAirSummary(context, state)
  val isTimerRunning = state.timer.isRunning
  val isVideoPlaying = hasMedia && state.overlay.video.playing
  // Imagem no ar não tem pausa/posição (só vídeo): sem botão de pausar.
  val imageOnAir = hasMedia &&
    (state.overlay.mode == "image" || state.overlay.video.mediaType == "image")
  val showPauseToggle = canOperate &&
    ((hasMedia && !imageOnAir) || state.overlay.mode == "timer" || state.timer.isRunning)
  val isPlayingSomething = if (hasMedia) isVideoPlaying else isTimerRunning

  // Mesma transparência real das outras barras (0,96 era sólido).
  // Mesma transparência glass da nav superior/inferior, ao vivo ou não.
  val surfaceColor = glassSurfaceColor(reduceTransparency)
  val borderColor = if (isLive) ext.tealAccent else ext.hairline

  // Sem pulso infinito: animação eterna recompunha/desenhava a barra a
  // cada frame a reunião inteira (lag + bateria). Ponto estático.

  val barBorder =
    if (isLive) BorderStroke(1.5.dp, borderColor)
    else BorderStroke(1.dp, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(ext.glassHighlight, ext.hairline)))
  // Bloco 18/19: sem nada no ar a barra retrai p/ pílula (ponto +
  // "Nada no ar" uma vez); algo no ar expande p/ a barra completa.
  // Desfazer desacoplado do compacto: ação reversível expande a
  // bolha por 4 s (tempo de reverter vendo o resumo), depois ela
  // volta a pílula MANTENDO o Desfazer dentro até o undo expirar
  // (15 s no shell) — antes canUndo prendia a barra expandida os
  // 15 s inteiros. Encolher em tween de 150 ms, sem bounce.
  var undoExpanded by remember { mutableStateOf(false) }
  // Expande UMA vez por ação nova (undoKey): isLive/timer/papel
  // mudando depois não re-expande a mesma bolha já recolhida.
  var expandedUndoKey by rememberSaveable { mutableIntStateOf(0) }
  LaunchedEffect(undoKey) {
    if (undoKey > 0 && undoKey != expandedUndoKey) {
      expandedUndoKey = undoKey
      if (canUndo && canOperate && !isLive && !isTimerRunning) {
        undoExpanded = true
        delay(4_000)
        undoExpanded = false
      }
    }
  }
  LaunchedEffect(canUndo, isLive, isTimerRunning) {
    if (!canUndo || isLive || isTimerRunning) undoExpanded = false
  }
  val compact = !isLive && !isTimerRunning && !undoExpanded
  var overlayPreviewMaximized by remember { mutableStateOf(false) }
  val corner by animateDpAsState(
    if (compact) 999.dp else 22.dp,
    tween(if (compact) QUICK else STANDARD, easing = Ease),
    label = "noAirCorner",
  )
  @Composable
  fun barRowContent(showThumb: Boolean, narrowSplit: Boolean, showExpandButton: Boolean) {
    Row(
      Modifier.padding(
        start = if (showThumb) 8.dp else 14.dp,
        end = if (compact && !(canUndo && canOperate)) 14.dp else 6.dp,
        top = 6.dp,
        bottom = 6.dp,
      ).heightIn(min = if (compact && canUndo && canOperate) 48.dp else if (compact) 44.dp else 52.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      if (showThumb) {
        MiniOverlayFloatingThumb(
          state = state,
          host = host,
          clock = clock,
          yearText = yearText,
          compactSize = narrowSplit,
          onClick = { overlayPreviewMaximized = true },
        )
      } else {
        Box(
          Modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(if (isLive) ext.tealAccent else ext.muted)
        )
      }
      Column(
        Modifier
          .then(if (compact) Modifier else Modifier.weight(1f))
          .padding(horizontal = 2.dp)
          .semantics { liveRegion = LiveRegionMode.Polite },
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            stringResource(if (isLive) R.string.no_air_bar_live else R.string.no_air_bar_idle),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            maxLines = 1,
            color = if (isLive) ext.tealAccent else MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (!compact) NoAirClockText(state, clock, hasMedia)
        }
        // Expandida pelo Desfazer sem nada no ar: nomeia a ação
        // (cabeçalho já diz "Nada no ar" — resumo repetia isso).
        val summaryText =
          if (!isLive && canUndo && undoLabel.isNotBlank()) undoLabel else summary
        if (!compact && summaryText != stringResource(R.string.no_air_bar_idle)) Text(
          summaryText,
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = if (isLive) FontWeight.SemiBold else FontWeight.Normal,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = if (LocalDensity.current.fontScale > 1.3f) 2 else 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        AnimatedVisibility(visible = canUndo && canOperate, enter = fadeIn(), exit = fadeOut()) {
          val undoBg =
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = glassAlpha(reduceTransparency))
          FilledTonalIconButton(
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              onUndo()
            },
            colors = IconButtonDefaults.filledTonalIconButtonColors(
              containerColor = undoBg,
              contentColor = bestOnColor(undoBg),
            ),
            modifier = Modifier.size(48.dp).testTag("no_air_undo_button"),
          ) {
            Icon(
              Icons.AutoMirrored.Rounded.Undo,
              contentDescription = stringResource(R.string.no_air_bar_undo),
            )
          }
        }
        if (showPauseToggle) {
          val pauseBg = MaterialTheme.colorScheme.primary
          FilledTonalIconButton(
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onTogglePause()
            },
            colors = IconButtonDefaults.filledTonalIconButtonColors(
              containerColor = pauseBg,
              contentColor = bestOnColor(pauseBg),
            ),
            modifier = Modifier.size(48.dp).testTag("no_air_pause_button"),
          ) {
            Icon(
              if (isPlayingSomething) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
              contentDescription = stringResource(
                if (isPlayingSomething) R.string.no_air_bar_pause_cd else R.string.no_air_bar_resume_cd
              ),
            )
          }
        }
        if (canOperate && isLive) {
          FilledTonalIconButton(
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              onHideLive()
            },
            colors = IconButtonDefaults.filledTonalIconButtonColors(
              containerColor = ext.wineSoft,
              contentColor = ensureContrast(ext.wine, ext.wineSoft, 4.5f),
            ),
            modifier = Modifier.size(48.dp).testTag("no_air_hide_button"),
          ) {
            Icon(
              Icons.Rounded.VisibilityOff,
              contentDescription = stringResource(R.string.no_air_bar_hide_cd),
            )
          }
        }
        if (showExpandButton) {
          IconButton(
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              overlayPreviewMaximized = true
            },
            modifier = Modifier.size(48.dp).testTag("overlay_preview_expand_button"),
          ) {
            Icon(
              Icons.Rounded.Fullscreen,
              contentDescription = stringResource(R.string.mini_preview_expand_cd),
              tint = ext.tealAccent,
            )
          }
        }
      }
    }
  }

  Surface(
    shape = RoundedCornerShape(corner),
    color = surfaceColor,
    contentColor = MaterialTheme.colorScheme.onSurface,
    border = barBorder,
    shadowElevation = 4.dp,
    modifier =
      modifier
        .then(if (compact) Modifier.wrapContentWidth() else Modifier.fillMaxWidth())
        .animateContentSize(tween(if (compact) QUICK else STANDARD, easing = Ease))
        .testTag("persistent_no_air_bar"),
  ) {
    if (compact) {
      barRowContent(
        showThumb = false,
        narrowSplit = false,
        showExpandButton = MINI_OVERLAY_PREVIEW_ENABLED,
      )
    } else {
      BoxWithConstraints(Modifier.fillMaxWidth()) {
        val actionCount =
          (if (canUndo && canOperate) 1 else 0) +
            (if (showPauseToggle) 1 else 0) +
            (if (canOperate && isLive) 1 else 0)
        val fontScale = LocalDensity.current.fontScale
        val showThumb =
          MINI_OVERLAY_PREVIEW_ENABLED && isLive &&
            maxWidth >= (if (fontScale > 1.3f) 460.dp else 360.dp) &&
            (actionCount <= 2 || maxWidth >= 420.dp)
        barRowContent(
          showThumb = showThumb,
          narrowSplit = maxWidth < 420.dp,
          showExpandButton = MINI_OVERLAY_PREVIEW_ENABLED && !showThumb,
        )
      }
    }
  }

  if (MINI_OVERLAY_PREVIEW_ENABLED && overlayPreviewMaximized) {
    MiniOverlayMaximizedDialog(
      state = state,
      host = host,
      clock = clock,
      yearText = yearText,
      canOperate = canOperate,
      reduceTransparency = reduceTransparency,
      onTogglePause = onTogglePause,
      onHideLive = onHideLive,
      onOpenControl = onOpenControl,
      post = if (canOperate) post else null,
      onDismiss = { overlayPreviewMaximized = false },
    )
  }
}

internal data class GuidedStep(
  val kind: String,
  val label: String,
  val sub: String,
  val enabled: Boolean = true,
  val targetPartId: String = "",
)

/** Mesmo fluxo guiado do painel/remote web (guidedStepFor). */
internal fun guidedStep(context: Context, s: RemoteState, clock: LiveClock? = null): GuidedStep {
  val ov = s.overlay
  val tl = s.timeline
  val program = s.meeting?.program.orEmpty()
  val selected = program.firstOrNull { it.id == ov.selectedPartId }
  val partOnAir = ov.visible && ov.mode == "part"
  val timerOn = ov.visible && ov.mode == "timer"
  val coverOn = ov.visible && ov.mode == "cover"
  val mediaOn = mediaOnAir(s)
  if (s.meeting == null || program.isEmpty()) {
    return GuidedStep("week", context.str(R.string.guided_choose_week), context.str(R.string.guided_no_meeting))
  }
  if (partOnAir) {
    if (selected != null && selected.id != ov.activePartId) {
      return GuidedStep("updatePart", context.str(R.string.guided_update_part), context.str(R.string.guided_selected, selected.title), targetPartId = selected.id)
    }
    val idx = program.indexOfFirst { it.id == ov.activePartId }
    // Parte inserida: ocultar volta à parte pausada, não à seguinte.
    val returnPart =
      if (tl.insertionInsertedItemId == ov.activePartId)
        program.firstOrNull { it.id == tl.insertionReturnItemId }
      else null
    val after = returnPart ?: program.getOrNull(idx + 1)
    return GuidedStep("hidePart", context.str(R.string.guided_hide_part), after?.let { context.str(R.string.guided_next, it.title) } ?: context.str(R.string.guided_end_program))
  }
  if (tl.phase == "complete") return GuidedStep("done", context.str(R.string.guided_meeting_done), context.str(R.string.guided_timeline_closed), false)
  val hasTimerStep =
    s.settings.timelineTimerStepEnabled && tl.schedule.any { it.id == "pre-meeting-timer" }
  val openingSong = s.meeting.openingSong ?: s.meeting.songs.firstOrNull()
  val mediaStep =
    GuidedStep("media", context.str(R.string.guided_start_media), openingSong?.title ?: context.str(R.string.guided_no_song))
  if (tl.phase == "idle") {
    if (hasTimerStep) {
      if (s.timer.isRunning) return mediaStep
      val timerSecs = if (s.timer.durationSeconds > 0) s.timer.durationSeconds else s.settings.timelineOpeningSeconds
      return if (timerOn) GuidedStep("startTimer", context.str(R.string.guided_start_timer), "${context.str(R.string.guided_pre_meeting_count)} · ${fmt(timerSecs)}")
      else GuidedStep("showTimer", context.str(R.string.guided_show_timer), "${context.str(R.string.guided_before_opening_song)} · ${fmt(timerSecs)}")
    }
    return if (coverOn) mediaStep else GuidedStep("cover", context.str(R.string.guided_show_cover), mediaStep.sub)
  }
  if (tl.activeItemId == "pre-meeting-timer") {
    return if (tl.phase == "running") GuidedStep("media", mediaStep.label, "${mediaStep.sub} · ${fmt(clock?.let { timerRemainingSeconds(s.timer.durationSeconds, it.timerElapsedMs(s.timer)).coerceAtLeast(0) } ?: s.timer.remainingSeconds)}")
    else GuidedStep("startTimer", context.str(R.string.guided_start_timer), "${context.str(R.string.guided_pre_meeting_count)} · ${fmt(s.timer.durationSeconds)}")
  }
  if (tl.phase == "waiting" && tl.schedule.firstOrNull { it.id == tl.activeItemId }?.kind == "song") {
    return if (coverOn) mediaStep else GuidedStep("cover", context.str(R.string.guided_show_cover), mediaStep.sub)
  }
  if (tl.activeItemId == "opening-comments" && tl.phase != "running") {
    val secs = tl.schedule.firstOrNull { it.id == "opening-comments" }?.durationSeconds ?: 60
    return GuidedStep("opening", context.str(R.string.guided_opening_comments_start), "${context.str(R.string.guided_one_minute)} · ${fmt(secs)}")
  }
  val closingIdx = tl.schedule.indexOfFirst { it.id == "closing-comments" }
  val fromStudy =
    closingIdx > 0 && tl.schedule[closingIdx - 1].id == tl.activeItemId && tl.phase == "running"
  // Gate estrito (servidor/painel/remote): estudo running/concluído só.
  // Finais ready/paused ou esperado=finais sem estudo não oferecem.
  val closingUnlocked = closingCommentsUnlocked(tl)
  if (tl.activeItemId == "closing-comments" && tl.phase != "running" && closingUnlocked &&
    "closing-comments" !in tl.completedItemIds) {
    val secs = tl.schedule.firstOrNull { it.id == "closing-comments" }?.durationSeconds ?: 180
    return GuidedStep("closing", context.str(R.string.guided_closing_comments_start), "${context.str(R.string.guided_after_bible_study)} · ${fmt(secs)}")
  }
  // Só oferece os finais quando eles são o passo esperado (igual
  // painel/remote): estudo concluído sozinho não pode prender o
  // guiado nos finais depois deles feitos ou do cântico final
  // esperado — aí o passo é o cântico/fim, não reiniciar os finais.
  if (closingUnlocked && "closing-comments" !in tl.completedItemIds &&
    !(tl.activeItemId == "closing-comments" && tl.phase == "running") &&
    (tl.activeItemId == "closing-comments" ||
      tl.expectedItemId == "closing-comments" || fromStudy)) {
    return GuidedStep(
      "closing",
      if (fromStudy) context.str(R.string.guided_advance_closing) else context.str(R.string.guided_closing_comments_start),
      "${context.str(R.string.guided_after_bible_study)} · ${fmt(tl.schedule[closingIdx].durationSeconds)}",
    )
  }
  // Mostrar > ocultar > mostrar próxima: parte ativa da timeline fora
  // do ar com fase "running" = foi exibida e ocultada. O próximo passo
  // é o item SEGUINTE da timeline (parte/cântico/finais), nunca a mesma
  // parte de novo (antes o fallback caía na selecionada = a ocultada).
  if (tl.phase == "running" && !partOnAir && !mediaOn) {
    val activeIdx = tl.schedule.indexOfFirst { it.id == tl.activeItemId }
    val activeSeg = tl.schedule.getOrNull(activeIdx)
    if (activeSeg?.kind == "part") {
      val nextSeg = tl.schedule.drop(activeIdx + 1)
        .firstOrNull { it.kind != "placeholder" && !it.disabled }
      when (nextSeg?.kind) {
        "part" -> {
          val nextPart = program.firstOrNull { it.id == nextSeg.partId }
          if (nextPart != null) {
            return GuidedStep(
              "part",
              context.str(R.string.guided_show_next_part),
              nextPart.title,
              targetPartId = nextPart.id,
            )
          }
        }
        "song" -> return GuidedStep("song", context.str(R.string.guided_show_media), nextSeg.title)
        "closing" ->
          if (closingUnlocked) return GuidedStep(
            "closing",
            context.str(R.string.guided_closing_comments_start),
            "${context.str(R.string.guided_after_bible_study)} · ${fmt(nextSeg.durationSeconds)}",
          )
        "opening" ->
          return GuidedStep(
            "opening",
            context.str(R.string.guided_opening_comments_start),
            fmt(nextSeg.durationSeconds),
          )
        null ->
          return GuidedStep(
            "done",
            context.str(R.string.guided_meeting_done),
            context.str(R.string.guided_timeline_closed),
            false,
          )
      }
    }
  }
  // ready/paused: bloco preparado/congelado (parte fora do ar, pois parte
  // no ar já retornou acima). Oferecer a própria parte, não a "próxima".
  if (tl.phase == "ready" || tl.phase == "paused") {
    val activeSeg = tl.schedule.firstOrNull { it.id == tl.activeItemId }
    val activePart =
      activeSeg?.takeIf { it.kind == "part" }
        ?.let { seg -> program.firstOrNull { it.id == seg.partId } }
    if (activePart != null) {
      val paused = tl.phase == "paused"
      return GuidedStep(
        "part",
        context.str(if (paused) R.string.guided_resume_part else R.string.guided_show_part),
        context.str(
          if (paused) R.string.guided_part_paused else R.string.guided_part_prepared,
          activePart.title,
        ),
        targetPartId = activePart.id,
      )
    }
  }
  val expected = tl.schedule.firstOrNull { it.id == tl.expectedItemId }
  val active = tl.schedule.firstOrNull { it.id == tl.activeItemId }
  val songItem =
    when {
      expected?.kind == "song" -> expected
      active?.kind == "song" && tl.phase != "media" -> active
      else -> null
    }
  if (songItem != null && !mediaOn) {
    val song =
      listOfNotNull(s.meeting.openingSong).plus(s.meeting.songs).plus(s.meeting.watchtowerSongs)
        .firstOrNull { it.number == songItem.number && it.occurrence == songItem.occurrence }
        ?: s.meeting.songs.firstOrNull { it.number == songItem.number }
    return GuidedStep("song", context.str(R.string.guided_show_media), song?.title ?: context.str(R.string.guided_no_song))
  }
  val nextPart = listOf(tl.activeItemId, tl.expectedItemId)
    .mapNotNull { id -> tl.schedule.firstOrNull { it.id == id } }
    .firstOrNull { it.kind == "part" }
    ?.let { seg -> program.firstOrNull { it.id == seg.partId } }
    ?: selected
  return GuidedStep(
    "part",
    context.str(R.string.guided_show_next_part),
    nextPart?.title ?: context.str(R.string.guided_none_end),
    enabled = nextPart != null,
    targetPartId = nextPart?.id.orEmpty(),
  )
}

internal fun runGuided(context: Context, s: RemoteState, post: Poster) {
  val step = guidedStep(context, s)
  if (!step.enabled) return
  val program = s.meeting?.program.orEmpty()
  val selected = program.firstOrNull { it.id == step.targetPartId }
    ?: program.firstOrNull { it.id == s.overlay.selectedPartId }
  when (step.kind) {
    "showTimer" -> post("/api/action", sceneBody("timer"), context.str(R.string.notice_timer_on_air))
    "cover" -> post("/api/action", sceneBody("cover"), context.str(R.string.notice_cover_on_air))
    "startTimer" -> startCountdownNow(context, s, post)
    "media", "song" -> {
      val seg =
        s.timeline.schedule.firstOrNull { it.id == s.timeline.expectedItemId && it.kind == "song" }
          ?: s.timeline.schedule.firstOrNull { it.id == s.timeline.activeItemId && it.kind == "song" }
          // Após ocultar a parte, o cântico seguinte não é ativo nem
          // esperado: é o primeiro cântico depois do item ativo.
          ?: run {
            val idx = s.timeline.schedule.indexOfFirst { it.id == s.timeline.activeItemId }
            if (idx >= 0) {
              s.timeline.schedule.drop(idx + 1).firstOrNull { it.kind == "song" }
            } else {
              null
            }
          }
      val song =
        if (seg != null)
          displaySongs(s).firstOrNull { it.number == seg.number && it.occurrence == seg.occurrence }
            ?: displaySongs(s).firstOrNull { it.number == seg.number }
        else s.meeting?.openingSong ?: s.meeting?.songs?.firstOrNull()
      if (song != null) {
        post(
          "/api/video",
          JSONObject().putAll(
            "action" to "play",
            "id" to song.id,
            "sourceId" to song.sourceId.ifBlank { song.id },
            "url" to song.url.ifBlank { song.videoUrl },
            "title" to song.title,
            "poster" to song.poster,
            "duration" to song.durationSeconds,
            "sectionKey" to "song",
          ),
          song.title,
        )
      }
    }
    "opening" ->
      post("/api/action", JSONObject().put("action", "timelineOpeningStart"), context.str(R.string.notice_opening_comments))
    "closing" ->
      post("/api/action", JSONObject().put("action", "timelineClosingStart"), context.str(R.string.notice_closing_comments))
    "updatePart", "part" ->
      selected?.let { post("/api/action", sceneBody("part", it.id), context.str(R.string.notice_part_on_air, it.title)) }
    "hidePart" -> {
      post("/api/action", sceneBody("hide"), context.str(R.string.notice_hidden))
      // Inserção: backend já reseleciona a parte pausada; selecionar
      // a seguinte aqui roubava a seleção do retorno.
      if (s.timeline.insertionInsertedItemId == s.overlay.activePartId &&
        s.timeline.insertionInsertedItemId.isNotEmpty()) return
      // Próximo item da TIMELINE (cântico/finais no meio não são pulados):
      // só seleciona de verdade se ele for parte.
      val sched = s.timeline.schedule
      val curIdx = sched.indexOfFirst { it.partId == s.overlay.activePartId && it.kind == "part" }
      val next = if (curIdx >= 0) sched.drop(curIdx + 1).firstOrNull { it.kind != "placeholder" } else null
      if (next?.kind == "part" && next.partId.isNotBlank()) {
        post("/api/action", JSONObject().putAll("action" to "select", "partId" to next.partId), null)
      }
    }
  }
}

/** Contagem pré-reunião agora (startCountdownNowRemote): cena + duração + start. */
internal fun startCountdownNow(context: Context, s: RemoteState, post: Poster) {
  if (!(s.overlay.visible && s.overlay.mode == "timer")) {
    post("/api/action", sceneBody("timer"), null)
  }
  if (s.timer.displayMode == "clock") return // relógio: só mostra
  val seconds =
    if (s.timer.preMeetingExplicit && s.timer.durationSeconds > 0) s.timer.durationSeconds
    else s.settings.timelineOpeningSeconds.coerceAtLeast(1)
  post("/api/timer", JSONObject().putAll("action" to "setDuration", "value" to seconds), null)
  post("/api/timer", JSONObject().put("action", "start"), context.str(R.string.notice_timer_counting))
}

internal fun hhmmOf(epochMs: Long): String {
  val cal = java.util.Calendar.getInstance().apply { timeInMillis = epochMs }
  return "%02d:%02d".format(cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE))
}

/**
 * Botão guiado (Início/Timeline) com a escolha programado × manual do
 * painel/remote: iniciar o temporizador com horário de reunião futuro
 * abre "agora × programar para zerar no horário"; já programado, o
 * rótulo mostra o horário e o toque permite iniciar agora/cancelar.
 */
@Composable
internal fun GuidedActionButton(
  s: RemoteState,
  clock: LiveClock? = null,
  pendingPosts: Int = 0,
  calendarJson: JSONObject? = null,
  scheduledZeroAtMs: Long = 0L,
  onSchedule: (Long) -> Unit = {},
  onOpenWeek: () -> Unit = {},
  post: Poster,
) {
  val context = LocalContext.current
  val step = guidedStep(context, s, clock)
  var askSchedule by remember { mutableStateOf(false) }
  var askAdvance by remember { mutableStateOf(false) }
  val meetingTime =
    remember(s.settings, calendarJson) {
      val cal = java.util.Calendar.getInstance()
      meetingTimeToday(s.settings, calendarJson, cal.get(java.util.Calendar.DAY_OF_WEEK) - 1)
    }
  val targetMs =
    remember(meetingTime) {
      meetingTime?.let { hhmm ->
        java.util.Calendar.getInstance().apply {
          set(java.util.Calendar.HOUR_OF_DAY, hhmm.take(2).toInt())
          set(java.util.Calendar.MINUTE, hhmm.drop(3).toInt())
          set(java.util.Calendar.SECOND, 0)
          set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
      } ?: 0L
    }
  val scheduled = scheduledZeroAtMs > 0L && (step.kind == "startTimer" || step.kind == "showTimer")
  val label = if (scheduled) context.str(R.string.guided_timer_scheduled) else step.label
  val sub =
    if (scheduled) context.str(R.string.guided_timer_scheduled_sub, hhmmOf(scheduledZeroAtMs))
    else step.sub
  // Sem travar no ack: otimista+coalescência no post() absorvem toques
  // repetidos; desabilitar aqui era o clique "morto" (lag percebido).
  PrimaryAction(label, sub, step.enabled) {
    when {
      step.kind == "week" -> onOpenWeek()
      step.kind == "startTimer" || scheduled -> {
        when (
          guidedTimerStart(
            s.timer.displayMode,
            targetMs,
            System.currentTimeMillis(),
            alreadyScheduled = scheduled,
          )
        ) {
          GuidedTimerStart.SHOW_ONLY -> post("/api/action", sceneBody("timer"), context.str(R.string.notice_timer_on_air))
          GuidedTimerStart.START_NOW -> {
            onSchedule(0L)
            startCountdownNow(context, s, post)
          }
          GuidedTimerStart.ASK_SCHEDULE -> askSchedule = true
        }
      }
      step.kind in setOf("media", "song", "opening", "closing", "part") -> askAdvance = true
      else -> runGuided(context, s, post)
    }
  }
  if (askAdvance) {
    AlertDialog(
      onDismissRequest = { askAdvance = false },
      title = { LocalizedSheetContent(context) { Text(context.str(R.string.guided_advance_confirm_title)) } },
      text = { LocalizedSheetContent(context) { Text(context.str(R.string.guided_advance_confirm_body, step.sub)) } },
      confirmButton = {
        LocalizedSheetContent(context) {
        TextButton(
          onClick = {
            askAdvance = false
            // Revalida: outro operador pode ter avançado com o diálogo aberto.
            val fresh = guidedStep(context, s, clock)
            if (fresh.kind == step.kind && fresh.targetPartId == step.targetPartId) {
              runGuided(context, s, post)
            }
          },
          modifier = Modifier.heightIn(min = 48.dp).testTag("guided_advance_confirm"),
        ) { Text(context.str(R.string.guided_advance_confirm_action)) }
        }
      },
      dismissButton = {
        LocalizedSheetContent(context) {
        TextButton(
          onClick = { askAdvance = false },
          modifier = Modifier.heightIn(min = 48.dp),
        ) { Text(context.str(R.string.common_cancel)) }
        }
      },
    )
  }
  if (askSchedule) {
    val zeroAt = if (scheduled) scheduledZeroAtMs else targetMs
    AlertDialog(
      onDismissRequest = { askSchedule = false },
      title = { LocalizedSheetContent(context) { Text(context.str(R.string.timer_schedule_choice_title)) } },
      text = { LocalizedSheetContent(context) { Text(context.str(R.string.timer_schedule_choice_body, hhmmOf(zeroAt))) } },
      confirmButton = {
        LocalizedSheetContent(context) {
        TextButton(
          onClick = {
            askSchedule = false
            onSchedule(0L)
            startCountdownNow(context, s, post)
          },
          modifier = Modifier.heightIn(min = 48.dp).testTag("guided_timer_start_now"),
        ) { Text(context.str(R.string.timer_start_now)) }
        }
      },
      dismissButton = {
        LocalizedSheetContent(context) {
        Row {
          if (scheduled) {
            TextButton(
              onClick = {
                askSchedule = false
                onSchedule(0L)
              },
              modifier = Modifier.heightIn(min = 48.dp).testTag("guided_timer_cancel_scheduled"),
            ) { Text(context.str(R.string.timer_cancel_scheduled)) }
          } else {
            TextButton(
              onClick = {
                askSchedule = false
                if (!(s.overlay.visible && s.overlay.mode == "timer")) {
                  post("/api/action", sceneBody("timer"), context.str(R.string.notice_timer_on_air))
                }
                onSchedule(targetMs)
              },
              modifier = Modifier.heightIn(min = 48.dp).testTag("guided_timer_schedule_later"),
            ) { Text(context.str(R.string.timer_schedule_later, hhmmOf(targetMs))) }
          }
          TextButton(
            onClick = { askSchedule = false },
            modifier = Modifier.heightIn(min = 48.dp),
          ) { Text(context.str(R.string.common_cancel)) }
        }
        }
      },
    )
  }
}

/**
 * Próxima deixa (smartNextCue do painel / nextPart do /remote): respeita
 * nextCueBehavior — só preparar ou pôr no ar — e nomeia o alvo.
 * Desabilitado na última parte/sem programa.
 */
@Composable
internal fun NextCueButton(s: RemoteState, pendingPosts: Int = 0, post: Poster) {
  val context = LocalContext.current
  val haptics = LocalHapticFeedback.current
  val target = nextCueTarget(s)
  val air = s.settings.nextCueBehavior == "air"
  val label =
    when {
      target == null && (s.meeting?.program?.size ?: 0) >= 2 ->
        context.str(R.string.next_cue_last)
      target == null -> context.str(R.string.next_cue_unavailable)
      air -> context.str(R.string.next_cue_air, target.title)
      else -> context.str(R.string.next_cue_prepare, target.title)
    }
  OutlinedButton(
    onClick = {
      if (target == null) return@OutlinedButton
      haptics.performHapticFeedback(HapticFeedbackType.LongPress)
      post(
        "/api/action",
        JSONObject().put("action", "nextCue"),
        context.str(
          if (air) R.string.next_cue_on_air_notice else R.string.next_cue_prepared_notice,
          target.title,
        ),
      )
    },
    enabled = target != null,
    shape = RoundedCornerShape(PanelRadius.button),
    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("next_cue_button"),
  ) {
    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
    Spacer(Modifier.width(8.dp))
    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
internal fun EmptyStateCard(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  title: String,
  body: String,
  actionLabel: String? = null,
  onAction: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val ext = LocalMeetingPanelColors.current
  Card(
    shape = RoundedCornerShape(PanelRadius.card),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = glassBorder(),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = ext.tealAccent,
        modifier = Modifier.size(36.dp),
      )
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
      )
      Text(
        text = body,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
      )
      if (actionLabel != null && onAction != null) {
        Spacer(Modifier.height(4.dp))
        Button(
          onClick = onAction,
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Text(actionLabel)
        }
      }
    }
  }
}


/**
 * Categoria recolhível (configurações inicial/pareado e cards do
 * Início): cabeçalho tocável ≥48dp com chevron, conteúdo anima
 * expand/shrink sem bounce; estado sobrevive a rotação (saveable).
 */
@Composable
internal fun CollapsibleCategory(
  title: String,
  testTag: String,
  initiallyExpanded: Boolean = true,
  // Modo controlado (accordion): quem chama guarda qual categoria está
  // aberta e fecha as outras ao abrir uma (pedido Andrey bloco 28).
  expandedOverride: Boolean? = null,
  onExpandedChange: ((Boolean) -> Unit)? = null,
  content: @Composable () -> Unit,
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  var ownExpanded by rememberSaveable(testTag) { mutableStateOf(initiallyExpanded) }
  val expanded = expandedOverride ?: ownExpanded
  Column(Modifier.fillMaxWidth()) {
    Row(
      Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .clip(RoundedCornerShape(PanelRadius.button))
        .semantics(mergeDescendants = true) {
          role = Role.Button
          stateDescription =
            context.str(
              if (expanded) R.string.category_expanded_state
              else R.string.category_collapsed_state
            )
        }
        .clickable {
          haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          val next = !expanded
          ownExpanded = next
          onExpandedChange?.invoke(next)
        }
        .padding(horizontal = 4.dp, vertical = 6.dp)
        .testTag(testTag),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Box(
        Modifier.width(18.dp).height(3.dp).clip(RoundedCornerShape(PanelRadius.pill))
          .background(ext.tealAccent)
      )
      Text(
        title.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.weight(1f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      // Chevron único girando (trocar o ícone piscava no abrir/fechar).
      val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(STANDARD, easing = Ease),
        label = "category_chevron",
      )
      Icon(
        Icons.Rounded.ExpandMore,
        contentDescription = null,
        tint = ext.tealAccent,
        modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
      )
    }
    // Abrir/fechar com a MESMA duração e curva: no accordion, abrir uma
    // categoria fecha a anterior ao mesmo tempo; durações diferentes
    // (240×150) faziam a altura total oscilar — a tela subia/descia com
    // flicker (ex.: menu de atualização). Âncora no topo + clip: o
    // conteúdo nunca empurra o cabeçalho nem vaza durante a animação.
    AnimatedVisibility(
      visible = expanded,
      enter =
        expandVertically(
          animationSpec = tween(STANDARD, easing = Ease),
          expandFrom = Alignment.Top,
          clip = true,
        ) + fadeIn(tween(STANDARD, easing = Ease)),
      exit =
        shrinkVertically(
          animationSpec = tween(STANDARD, easing = Ease),
          shrinkTowards = Alignment.Top,
          clip = true,
        ) + fadeOut(tween(STANDARD, easing = Ease)),
    ) {
      Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) { content() }
    }
  }
}

/** Folha do relógio da barra No ar: só ela lê o tick. */
@Composable
internal fun NoAirClockText(
  state: RemoteState,
  clock: LiveClock,
  hasMedia: Boolean,
  color: Color? = null,
) {
  val liveClockText =
    when {
      hasMedia -> {
        val dur = effectiveMediaDurationSeconds(state)
        val pos = fmt(clock.mediaPositionSeconds(state.overlay.video.sessionId, state.overlay.video.currentTimeSeconds).toInt().coerceAtLeast(0))
        if (dur > 0) "$pos / ${fmt(dur.toInt())}" else pos
      }
      state.timer.isRunning -> {
        // Mesma conta exata do painel: duração − floor(elapsed/1s).
        val remaining =
          timerRemainingSeconds(state.timer.durationSeconds, clock.timerElapsedMs(state.timer))
        if (state.timer.displayMode == "stopwatch")
          fmt(stopwatchSeconds(clock.timerElapsedMs(state.timer)))
        else if (remaining < 0) "+${fmt(-remaining)}" else fmt(remaining)
      }
      state.overlay.visible && state.overlay.mode == "timer" && state.timer.remainingSeconds > 0 ->
        fmt(state.timer.remainingSeconds)
      else -> ""
    }
  if (liveClockText.isNotBlank()) {
    Text(
      liveClockText,
      fontSize = 12.sp,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      color = color ?: MaterialTheme.colorScheme.onSurface,
      style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
    )
  }
}
