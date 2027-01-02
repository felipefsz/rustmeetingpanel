package com.example.ui.remote

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.core.RemoteState
import com.example.core.nextCueTarget
import com.example.ui.LocalizedSheetContent
import com.example.ui.shell.glassAlpha
import com.example.ui.shell.glassBorder
import com.example.ui.shell.systemNavBottomPadding
import com.example.ui.SheetVisibility
import com.example.ui.str
import com.example.ui.theme.LifeWine
import com.example.ui.theme.LifeWineDark
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.TealAccentDark
import com.example.ui.theme.bestOnColor
import kotlinx.coroutines.delay
import org.json.JSONObject

/**
 * Prévia 16:9 APROXIMADA do `/overlay` (bloco 41, AI Studio bloco 5
 * corrigido): reconstrução em Compose a partir do estado do servidor,
 * NÃO é o overlay real do OBS e pode diferir dele. Miniatura na barra
 * "No ar" + maximizada com pinça/zoom, como Mídias.
 *
 * Correções dos críticos sobre o ZIP: lower third como camada sobre
 * qualquer cena; capa/texto do ano seguindo a variante real (loop
 * incluído); ações ao vivo em vinho com selo AO VIVO e confirmação
 * de alvo congelado (nada de FilterChip postando no toque); palco
 * cabe em paisagem e ignora a fonte do sistema (é imagem do overlay);
 * um único nó semântico por palco p/ TalkBack.
 */
@Composable
internal fun MiniOverlayFloatingThumb(
  state: RemoteState,
  host: String,
  clock: LiveClock,
  yearText: String = "",
  compactSize: Boolean = false,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (!MINI_OVERLAY_PREVIEW_ENABLED) return
  val context = LocalContext.current
  val haptics = LocalHapticFeedback.current
  val model = remember(state, yearText) { resolveMiniOverlayPreview(state, yearText) }
  val modeLabel = overlayModeLabel(model.kind)
  val thumbWidth = if (compactSize) 72.dp else 84.dp
  val thumbHeight = if (compactSize) 40.dp else 48.dp
  val ltNames = model.speakers.joinToString(" · ") { it.name }
  val cd =
    context.str(R.string.mini_preview_approx_cd) + ": " + modeLabel +
      if (ltNames.isNotBlank()) {
        " · " + ltNames
      } else {
        ""
      }

  Box(
    modifier =
      modifier
        // Tamanho explícito: alvo de toque e bounds semânticos reais
        // (run 228: nó existia mas não era "displayed" p/ o teste).
        .width(thumbWidth)
        .heightIn(min = 48.dp)
        // testTag ANTES do clearAndSetSemantics: depois dele o
        // Compose descarta a tag e o nó some da árvore (run 228).
        .testTag("overlay_preview_thumb")
        .clickable(
          onClickLabel = context.str(R.string.mini_preview_expand_cd),
          role = Role.Button,
        ) {
          haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onClick()
        }
        .clearAndSetSemantics { contentDescription = cd },
    contentAlignment = Alignment.Center,
  ) {
    Box(
      Modifier
        .width(thumbWidth)
        .height(thumbHeight)
        .clip(RoundedCornerShape(8.dp))
        .border(glassBorder(onDark = true), RoundedCornerShape(8.dp))
    ) {
      MiniOverlayPreviewStage(
        state = state,
        model = model,
        modeLabel = modeLabel,
        host = host,
        clock = clock,
        yearText = yearText,
        compactThumb = true,
      )
    }
  }
}

/** Ação ao vivo da prévia, congelada ao abrir a confirmação. */
internal data class FrozenPreviewLiveAction(
  val title: String,
  val detail: String,
  val body: JSONObject,
  val notice: String?,
  /** Parte-alvo da próxima deixa; null nas outras ações. */
  val nextCuePartId: String? = null,
  val isNextCue: Boolean = false,
)

internal fun previewLiveConfirmEnabled(
  frozen: FrozenPreviewLiveAction,
  currentNextCuePartId: String?,
): Boolean =
  if (frozen.isNextCue) {
    frozen.nextCuePartId != null && frozen.nextCuePartId == currentNextCuePartId
  } else {
    true
  }

@Composable
internal fun MiniOverlayMaximizedDialog(
  state: RemoteState,
  host: String,
  clock: LiveClock,
  yearText: String = "",
  canOperate: Boolean,
  reduceTransparency: Boolean,
  onTogglePause: () -> Unit,
  onHideLive: () -> Unit,
  onOpenControl: () -> Unit,
  post: Poster? = null,
  onDismiss: () -> Unit,
) {
  if (!MINI_OVERLAY_PREVIEW_ENABLED) return
  val context = LocalContext.current
  val haptics = LocalHapticFeedback.current
  val model = remember(state, yearText) { resolveMiniOverlayPreview(state, yearText) }
  val modeLabel = overlayModeLabel(model.kind)
  var controlsVisible by remember { mutableStateOf(true) }
  var pendingLive by remember { mutableStateOf<FrozenPreviewLiveAction?>(null) }
  val fsBarColor = Color(0xFF171A1B).copy(alpha = glassAlpha(reduceTransparency))
  val imageOnAir = mediaOnAir(state) &&
    (state.overlay.mode == "image" || state.overlay.video.mediaType == "image")
  val showPause =
    canOperate &&
      (state.overlay.mode == "timer" || state.timer.isRunning ||
        (mediaOnAir(state) && !imageOnAir))
  val isRunningTimer = state.timer.isRunning
  val fontScale = LocalDensity.current.fontScale
  // Diálogo conta como modal aberto (bloco 40/41): volume físico
  // não age por trás e aviso não expira escondido atrás dele.
  DisposableEffect(Unit) {
    SheetVisibility.openCount++
    onDispose { SheetVisibility.openCount-- }
  }
  LaunchedEffect(canOperate, post) {
    if (!canOperate || post == null) pendingLive = null
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    LocalizedSheetContent(context) {
    Box(
      Modifier.fillMaxSize().background(Color(0xFF0E1011)).testTag("mini_overlay_fullscreen")
    ) {
      ZoomableMediaBox(
        Modifier.fillMaxSize(),
        onTap = { controlsVisible = !controlsVisible },
        onSwipeDown = onDismiss,
      ) {
        // Palco cabe na altura (paisagem): largura = min(largura,
        // altura×16/9), reservando respiro p/ as barras glass.
        BoxWithConstraints(
          Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp),
          contentAlignment = Alignment.Center,
        ) {
          // Paisagem: reserva as barras glass p/ não cobrirem o
          // palco (LT embaixo, topo da cena em cima).
          val reserveTop = if (maxHeight < 520.dp) 68.dp else 0.dp
          val reserveBottom = if (maxHeight < 520.dp) 196.dp else 0.dp
          val availHeight = (maxHeight - reserveTop - reserveBottom).coerceAtLeast(120.dp)
          val stageWidth =
            minOf(maxWidth, (availHeight * 16f / 9f), 920.dp)
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = OverlayStageBg,
            border = glassBorder(onDark = true),
            shadowElevation = 6.dp,
            modifier =
              Modifier.align(Alignment.Center)
                .offset(y = (reserveTop - reserveBottom) / 2)
                .width(stageWidth).aspectRatio(16f / 9f),
          ) {
            val ltNames = model.speakers.joinToString(" · ") { it.name }
            Box(
              Modifier.clearAndSetSemantics {
                contentDescription =
                  context.str(R.string.mini_preview_approx_cd) + ": " + modeLabel +
                    if (model.headline.isNotBlank()) " · " + model.headline else "" +
                    if (ltNames.isNotBlank() &&
                      model.kind != MiniOverlayPreviewKind.SPEAKER
                    ) {
                      " · " + ltNames
                    } else {
                      ""
                    }
              }
            ) {
              MiniOverlayPreviewStage(
                state = state,
                model = model,
                modeLabel = modeLabel,
                host = host,
                clock = clock,
                yearText = yearText,
                compactThumb = false,
              )
            }
          }
        }
      }

      // Rótulo aproximada sempre visível, mesmo com controles ocultos.
      Surface(
        shape = RoundedCornerShape(999.dp),
        color = Color(0xCC171A1B),
        contentColor = Color(0xFFF4F1EA),
        border = glassBorder(onDark = true),
        modifier = Modifier.align(Alignment.TopStart)
          .statusBarsPadding()
          .padding(start = 12.dp, top = 76.dp)
          .testTag("mini_overlay_approx_chip")
          .clearAndSetSemantics {
            contentDescription = context.str(R.string.mini_preview_approx_cd)
          },
      ) {
        Text(
          text = context.str(R.string.mini_preview_approx),
          Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
        )
      }

      AnimatedVisibility(
        visible = controlsVisible,
        enter = fadeIn(tween(QUICK, easing = Ease)) +
          slideInVertically(tween(QUICK, easing = Ease)) { -it / 2 },
        exit = fadeOut(tween(QUICK, easing = Ease)) +
          slideOutVertically(tween(QUICK, easing = Ease)) { -it / 2 },
        modifier = Modifier.align(Alignment.TopCenter),
      ) {
        Row(
          Modifier.widthIn(max = 920.dp).fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(fsBarColor)
            .border(glassBorder(onDark = true), RoundedCornerShape(999.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          IconButton(
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onDismiss()
            },
            modifier = Modifier.size(48.dp).testTag("mini_overlay_fullscreen_close"),
          ) {
            Icon(
              Icons.Rounded.Close,
              contentDescription = context.str(R.string.nav_back_cd),
              tint = Color(0xFFF4F1EA),
            )
          }
          Text(
            text = model.headline.ifBlank { modeLabel },
            color = Color(0xFFF4F1EA),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          val statusLabel =
            context.str(if (model.isLive) R.string.seal_on_air else R.string.mini_preview_standby)
          Surface(
            shape = RoundedCornerShape(999.dp),
            color = if (model.isLive) LifeWine else Color(0xFF2B3133),
            contentColor =
              if (model.isLive) bestOnColor(LifeWine) else Color(0xFFD5DCD9),
            modifier =
              Modifier.testTag("mini_overlay_status_chip").clearAndSetSemantics {
                contentDescription = context.str(R.string.mini_preview_status_cd, statusLabel)
              },
          ) {
            Text(
              text = statusLabel,
              Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              fontWeight = FontWeight.Bold,
              fontSize = 12.sp,
              maxLines = 1,
            )
          }
          if (fontScale < 1.3f) {
            NoAirClockText(
              state = state,
              clock = clock,
              hasMedia = false,
              color = Color(0xFFF4F1EA),
            )
          }
        }
      }

      AnimatedVisibility(
        visible = controlsVisible,
        enter = fadeIn(tween(QUICK, easing = Ease)) +
          slideInVertically(tween(QUICK, easing = Ease)) { it / 2 },
        exit = fadeOut(tween(QUICK, easing = Ease)) +
          slideOutVertically(tween(QUICK, easing = Ease)) { it / 2 },
        modifier = Modifier.align(Alignment.BottomCenter),
      ) {
        Column(
          Modifier.widthIn(max = 920.dp).fillMaxWidth()
            .padding(
              start = 12.dp,
              end = 12.dp,
              top = 8.dp,
              bottom = systemNavBottomPadding(minGap = 8.dp),
            )
            .clip(RoundedCornerShape(28.dp))
            .background(fsBarColor)
            .border(glassBorder(onDark = true), RoundedCornerShape(28.dp))
            .heightIn(max = 340.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = modeLabel,
              color = TealAccentDark,
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
            )
            if (fontScale <= 1.3f) Text(
              text = context.str(R.string.mini_preview_pinch_hint),
              color = Color(0xFFD0D5D3),
              style = MaterialTheme.typography.bodySmall,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
            Text(
              text = context.str(R.string.mini_preview_approx),
              color = Color(0xFF9BA5A2),
              style = MaterialTheme.typography.labelSmall,
              maxLines = 1,
              modifier = Modifier.testTag("mini_overlay_approx_label"),
            )
          }
          if (canOperate && post != null) {
            OverlayQuickSceneBar(
              state = state,
              model = model,
              onLiveAction = { pendingLive = it },
            )
          }
          // Fonte grande: botões empilham em vez de truncar.
          val stackButtons = fontScale > 1.3f
          val actions: @Composable (Modifier) -> Unit = { btnModifier ->
            if (showPause) {
              Button(
                onClick = {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  onTogglePause()
                },
                colors = ButtonDefaults.buttonColors(
                  containerColor = MaterialTheme.colorScheme.primary,
                  contentColor = bestOnColor(MaterialTheme.colorScheme.primary),
                ),
                modifier = btnModifier.heightIn(min = 48.dp)
                  .testTag("mini_overlay_fullscreen_pause"),
              ) {
                Icon(
                  if (isRunningTimer) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                  contentDescription = null,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                  text = stringResource(
                    if (isRunningTimer) R.string.timer_pause else R.string.timer_start
                  ),
                  maxLines = 1,
                )
              }
            }
            if (canOperate && model.isLive) {
              OutlinedButton(
                onClick = {
                  if (mediaOnAir(state) || post == null) {
                    // Mídia: confirmação do host por cima, sem fechar.
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onHideLive()
                  } else {
                    pendingLive =
                      FrozenPreviewLiveAction(
                        title = context.str(R.string.home_hide),
                        detail = context.str(R.string.search_confirm_hide_body),
                        body = sceneBody("hide"),
                        notice = context.str(R.string.notice_hidden),
                      )
                  }
                },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFF4F1EA)),
                border = BorderStroke(1.dp, Color(0x66F4F1EA)),
                modifier = btnModifier.heightIn(min = 48.dp)
                  .testTag("mini_overlay_fullscreen_hide"),
              ) {
                Icon(
                  Icons.Rounded.VisibilityOff,
                  contentDescription = null,
                  tint = Color(0xFFF4F1EA),
                )
                Spacer(Modifier.width(6.dp))
                Text(context.str(R.string.home_hide), maxLines = 1)
              }
            }
            OutlinedButton(
              onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onDismiss()
                onOpenControl()
              },
              colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFF4F1EA)),
              border = BorderStroke(1.dp, Color(0x66F4F1EA)),
              modifier = btnModifier.heightIn(min = 48.dp)
                .testTag("mini_overlay_fullscreen_action"),
            ) {
              Icon(
                Icons.Rounded.Tune,
                contentDescription = null,
                tint = Color(0xFFF4F1EA),
              )
              Spacer(Modifier.width(6.dp))
              Text(
                context.str(R.string.mini_preview_open_control),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
          if (stackButtons) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              actions(Modifier.fillMaxWidth())
            }
          } else {
            Row(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              actions(Modifier.weight(1f))
            }
          }
        }
      }
    }
    }
  }

  // Confirmação de ação ao vivo com alvo congelado (padrão bloco 39).
  val frozen = pendingLive
  if (frozen != null && post != null) {
    val confirmEnabled =
      previewLiveConfirmEnabled(frozen, nextCueTarget(state)?.id)
    AlertDialog(
      onDismissRequest = { pendingLive = null },
      title = { LocalizedSheetContent(context) { Text(frozen.title) } },
      text = {
        LocalizedSheetContent(context) {
        Text(
          context.str(R.string.search_confirm_body, frozen.detail) +
            if (!confirmEnabled && frozen.nextCuePartId != null) {
              "\n\n" + context.str(R.string.search_confirm_changed)
            } else {
              ""
            }
        )
        }
      },
      confirmButton = {
        LocalizedSheetContent(context) {
        Button(
          enabled = confirmEnabled,
          onClick = {
            pendingLive = null
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            post("/api/action", frozen.body, frozen.notice)
          },
          colors = ButtonDefaults.buttonColors(
            containerColor = LifeWine,
            contentColor = bestOnColor(LifeWine),
          ),
          modifier = Modifier.heightIn(min = 48.dp).testTag("mini_overlay_live_confirm"),
        ) {
          Text(context.str(R.string.search_confirm_action))
        }
        }
      },
      dismissButton = {
        LocalizedSheetContent(context) {
        TextButton(
          onClick = { pendingLive = null },
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Text(context.str(R.string.common_cancel))
        }
        }
      },
    )
  }
}

@Composable
private fun OverlayQuickSceneBar(
  state: RemoteState,
  model: MiniOverlayPreviewModel,
  onLiveAction: (FrozenPreviewLiveAction) -> Unit,
) {
  val context = LocalContext.current
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(999.dp),
        color = LifeWine,
        contentColor = bestOnColor(LifeWine),
      ) {
        Text(
          text = context.str(R.string.search_live_chip),
          Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
        )
      }
      Text(
        text = context.str(R.string.mini_preview_live_section),
        color = LifeWineDark,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Row(
      Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .testTag("mini_overlay_quick_bar"),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      val coverMode =
        state.settings.coverDisplayMode.takeIf { it.isNotBlank() && it != "yeartext" }
          ?: "cover"
      QuickLiveButton(
        label = context.str(R.string.mini_preview_quick_cover),
        icon = Icons.Rounded.Image,
        active = model.kind == MiniOverlayPreviewKind.COVER &&
          model.coverVariant != "yeartext",
        enabled = true,
        testTag = "mini_overlay_quick_cover",
      ) {
        onLiveAction(
          FrozenPreviewLiveAction(
            title = context.str(R.string.mini_preview_quick_cover),
            detail = context.str(R.string.mini_preview_confirm_cover_body),
            body = sceneBody("cover", coverDisplay = coverMode),
            notice = context.str(R.string.mini_preview_quick_cover),
          )
        )
      }
      QuickLiveButton(
        label = context.str(R.string.mini_preview_quick_yeartext),
        icon = Icons.AutoMirrored.Rounded.MenuBook,
        active = model.coverVariant == "yeartext",
        // Desligado nas configurações o overlay real mostra capa:
        // botão desabilitado em vez de prometer texto do ano.
        enabled = state.settings.coverYearTextEnabled,
        testTag = "mini_overlay_quick_yeartext",
      ) {
        onLiveAction(
          FrozenPreviewLiveAction(
            title = context.str(R.string.mini_preview_quick_yeartext),
            detail = context.str(R.string.mini_preview_confirm_yeartext_body),
            body = sceneBody("cover", coverDisplay = "yeartext"),
            notice = context.str(R.string.mini_preview_quick_yeartext),
          )
        )
      }
      QuickLiveButton(
        label = context.str(R.string.mini_preview_quick_timer),
        icon = Icons.Rounded.Timer,
        active = model.kind == MiniOverlayPreviewKind.TIMER,
        enabled = true,
        testTag = "mini_overlay_quick_timer",
      ) {
        onLiveAction(
          FrozenPreviewLiveAction(
            title = context.str(R.string.mini_preview_quick_timer),
            detail = context.str(R.string.mini_preview_confirm_timer_body),
            body = sceneBody("timer"),
            notice = context.str(R.string.mini_preview_quick_timer),
          )
        )
      }
      val cueTarget = nextCueTarget(state)
      QuickLiveButton(
        label = context.str(R.string.mini_preview_quick_next),
        icon = Icons.Rounded.SkipNext,
        active = false,
        enabled = cueTarget != null,
        testTag = "mini_overlay_quick_next",
      ) {
        onLiveAction(
          FrozenPreviewLiveAction(
            title = context.str(R.string.mini_preview_quick_next),
            detail =
              when {
                cueTarget == null -> context.str(R.string.next_cue_unavailable)
                state.settings.nextCueBehavior == "air" ->
                  context.str(R.string.next_cue_air, cueTarget.title)
                else -> context.str(R.string.next_cue_prepare, cueTarget.title)
              },
            body = JSONObject().put("action", "nextCue"),
            notice = context.str(R.string.mini_preview_quick_next),
            nextCuePartId = cueTarget?.id,
            isNextCue = true,
          )
        )
      }
    }
  }
}

@Composable
private fun QuickLiveButton(
  label: String,
  icon: ImageVector,
  active: Boolean,
  enabled: Boolean,
  testTag: String,
  onClick: () -> Unit,
) {
  OutlinedButton(
    onClick = onClick,
    enabled = enabled,
    colors = ButtonDefaults.outlinedButtonColors(
      containerColor = if (active) LifeWine else Color(0xFF23292B),
      contentColor = if (active) bestOnColor(LifeWine) else LifeWineDark,
      disabledContainerColor = Color(0xFF23292B),
      disabledContentColor = Color(0xFF8A9390),
    ),
    border = BorderStroke(
      1.dp,
      if (active) LifeWine else LifeWineDark.copy(alpha = 0.7f),
    ),
    modifier =
      Modifier.heightIn(min = 48.dp)
        .semantics { if (active) stateDescription = label }
        .testTag(testTag),
  ) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
    Spacer(Modifier.width(6.dp))
    Text(label, maxLines = 1)
  }
}

@Composable
private fun MiniOverlayPreviewStage(
  state: RemoteState,
  model: MiniOverlayPreviewModel,
  modeLabel: String,
  host: String,
  clock: LiveClock,
  yearText: String,
  compactThumb: Boolean,
) {
  val ext = LocalMeetingPanelColors.current
  val palette = remember(state.meeting) { resolveOverlayPalette(state) }
  val density = LocalDensity.current

  // Loop capa↔texto do ano (cover-yeartext): capa primeiro, alterna a
  // cada delay, como o overlay real. Fase local da prévia (aproximada).
  var loopElapsedSec by remember(model.coverVariant, model.coverDelaySeconds, yearText) {
    mutableLongStateOf(0L)
  }
  val looping = model.kind == MiniOverlayPreviewKind.COVER &&
    model.coverVariant == "cover-yeartext"
  LaunchedEffect(looping, model.coverDelaySeconds) {
    if (!looping) return@LaunchedEffect
    loopElapsedSec = 0L
    while (true) {
      delay(1_000L)
      loopElapsedSec += 1L
    }
  }
  val showLoopYearText =
    looping && coverLoopShowsYearText(loopElapsedSec, model.coverDelaySeconds) &&
      (state.settings.raw.optString("coverYearTextManual").trim().isNotBlank() ||
        yearText.isNotBlank())
  val effectiveKind =
    if (showLoopYearText) MiniOverlayPreviewKind.YEARTEXT else model.kind
  val effectiveHeadline =
    if (showLoopYearText) {
      state.settings.raw.optString("coverYearTextManual").trim().ifBlank { yearText.trim() }
    } else {
      model.headline
    }

  // Palco é imagem do overlay: fonte do sistema não multiplica o
  // canvas (a 2× o texto clipava e a prévia mentia). Chrome fora
  // daqui continua escalando normalmente.
  CompositionLocalProvider(
    LocalDensity provides Density(density.density, fontScale = 1f)
  ) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
      val canvasScale = (maxWidth.value / 1920f).coerceAtLeast(0.02f)
      val userTypeScale = remember(state.settings.raw) { overlayUserTypeScale(state) }
      val coverTypeScale = remember(state.settings.raw) { overlayCoverTypeScale(state) }

      val scene: @Composable (MiniOverlayPreviewKind) -> Unit = { kind ->
        when (kind) {
          MiniOverlayPreviewKind.HIDDEN ->
            MiniHiddenStage(
              title = stringResource(R.string.mini_preview_nothing_on_air),
              compactThumb = compactThumb,
            )

          MiniOverlayPreviewKind.YEARTEXT ->
            MiniYearTextOverlayScene(
              rawYearText = effectiveHeadline,
              palette = palette,
              canvasScale = canvasScale,
              coverTypeScale = coverTypeScale,
              compactThumb = compactThumb,
            )

          MiniOverlayPreviewKind.COVER ->
            MiniCoverOverlayScene(
              state = state,
              host = host,
              palette = palette,
              canvasScale = canvasScale,
              coverTypeScale = coverTypeScale,
              compactThumb = compactThumb,
            )

          MiniOverlayPreviewKind.PART ->
            MiniPartOverlayScene(
              state = state,
              host = host,
              palette = palette,
              canvasScale = canvasScale,
              userTypeScale = userTypeScale,
              compactThumb = compactThumb,
            )

          MiniOverlayPreviewKind.TIMER ->
            MiniTimerOverlayScene(
              state = state,
              clock = clock,
              palette = palette,
              canvasScale = canvasScale,
              userTypeScale = userTypeScale,
              compactThumb = compactThumb,
            )

          MiniOverlayPreviewKind.SPEAKER ->
            MiniSpeakerOverlayStage(
              state = state,
              palette = palette,
              canvasScale = canvasScale,
              userTypeScale = userTypeScale,
              compactThumb = compactThumb,
            )

          MiniOverlayPreviewKind.QR, MiniOverlayPreviewKind.RESOURCE ->
            MiniQrOverlayScene(
              state = state,
              palette = palette,
              canvasScale = canvasScale,
              userTypeScale = userTypeScale,
              compactThumb = compactThumb,
            )

          MiniOverlayPreviewKind.VIDEO, MiniOverlayPreviewKind.IMAGE ->
            MiniMediaOverlayStage(
              state = state,
              host = host,
              title = model.headline.ifBlank { modeLabel },
              isImage = kind == MiniOverlayPreviewKind.IMAGE,
              playing = state.overlay.video.playing,
              accentColor = ext.tealAccent,
              compactThumb = compactThumb,
            )
        }
      }

      if (compactThumb) {
        scene(effectiveKind)
      } else {
        // Troca de cena suave no maximizado (380 ms, sem bounce);
        // miniatura instantânea p/ não atrasar o estado.
        Crossfade(
          targetState = effectiveKind,
          animationSpec = tween(380, easing = Ease),
          label = "overlayPreviewScene",
        ) { kind -> scene(kind) }
      }

      // Lower third por cima de qualquer cena (camada independente
      // no overlay real); no modo speaker a cena já é o LT.
      if (model.speakers.isNotEmpty() &&
        effectiveKind != MiniOverlayPreviewKind.SPEAKER
      ) {
        MiniSpeakerOverlayStage(
          state = state,
          palette = palette,
          canvasScale = canvasScale,
          userTypeScale = userTypeScale,
          compactThumb = compactThumb,
          overScene = true,
        )
      }
    }
  }
}
