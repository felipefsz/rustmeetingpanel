package com.example.ui.remote

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.core.RemoteState
import com.example.core.pendingSeekBaseSeconds
import com.example.core.relativeSeekTargetSeconds
import com.example.ui.LocalizedSheetContent
import com.example.ui.shell.glassAlpha
import com.example.ui.shell.glassBorder
import com.example.ui.shell.glassSurfaceColor
import com.example.ui.shell.systemNavBottomPadding
import com.example.ui.str
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.PanelRadius
import com.example.ui.theme.bestOnColor
import kotlinx.coroutines.delay
import org.json.JSONObject

/**
 * Miniplayer em TODAS as abas quando há mídia no ar: vídeo mudo
 * sincronizado, minutagem da âncora única (mesma do No ar), pausar/
 * retomar, ocultar e maximizar (tela cheia com pinch).
 */
@Composable
internal fun MiniPlayerBar(
  s: RemoteState,
  host: String,
  canOperate: Boolean,
  clock: LiveClock,
  reduceTransparency: Boolean,
  onTogglePause: () -> Unit,
  onHideLive: () -> Unit,
  modifier: Modifier = Modifier,
  // Tela cheia: seek/volume vão ao servidor (mesmas ações do
  // preview de Mídias); defaults vazios p/ previews/testes.
  onSeek: (Double) -> Unit = {},
  post: Poster? = null,
  live: Boolean = true,
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val v = s.overlay.video
  var maximized by remember { mutableStateOf(false) }
  // Player único thumb/tela cheia (maximizar não recria nem rebuffera).
  val syncedPlayer = rememberSyncedMutedPlayer(host, s, clock, live)

  Surface(
    shape = RoundedCornerShape(22.dp),
    color = glassSurfaceColor(reduceTransparency),
    contentColor = MaterialTheme.colorScheme.onSurface,
    border = glassBorder(),
    shadowElevation = 4.dp,
    modifier = modifier.fillMaxWidth().testTag("miniplayer_bar"),
  ) {
    Row(
      Modifier.padding(start = 8.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
        .heightIn(min = 56.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Box(
        Modifier.width(88.dp).height(52.dp)
          .clip(RoundedCornerShape(PanelRadius.floating))
          .clickable {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            maximized = true
          }
          .clearAndSetSemantics {}
          .testTag("miniplayer_thumb"),
      ) {
        // Uma instância de vídeo: maximizado, a thumb é só thumbnail.
        if (maximized) {
          MediaPreviewImage(
            host,
            remember(v.sessionId, v.sourceId, v.url, v.poster) { onAirMediaItem(s) },
          )
        } else {
          SyncedMutedVideo(host, s, syncedPlayer, Modifier.fillMaxSize())
        }
      }
      Column(Modifier.weight(1f)) {
        Text(
          stringResource(R.string.no_air_bar_live),
          fontSize = 11.sp,
          fontWeight = FontWeight.Bold,
          letterSpacing = 0.8.sp,
          color = ext.tealAccent,
          maxLines = 1,
        )
        Text(
          v.title.ifBlank { context.str(R.string.phase_media) },
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.SemiBold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        MiniPlayerTimeText(s, clock, Modifier.testTag("miniplayer_time"))
      }
      if (canOperate) {
        // Imagem no ar: sem pausar (só vídeo); ocultar/expandir ficam.
        val imageOnAir = v.mediaType == "image" || s.overlay.mode == "image"
        if (!imageOnAir) {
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
            modifier = Modifier.size(48.dp).testTag("miniplayer_pause_button"),
          ) {
            Icon(
              if (v.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
              contentDescription = stringResource(
                if (v.playing) R.string.no_air_bar_pause_cd else R.string.no_air_bar_resume_cd
              ),
            )
          }
        }
        FilledTonalIconButton(
          onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            onHideLive()
          },
          modifier = Modifier.size(48.dp).testTag("miniplayer_hide_button"),
        ) {
          Icon(
            Icons.Rounded.VisibilityOff,
            contentDescription = stringResource(R.string.home_hide),
          )
        }
      }
      IconButton(
        onClick = { maximized = true },
        modifier = Modifier.size(48.dp).testTag("miniplayer_expand_button"),
      ) {
        Icon(
          Icons.Rounded.Fullscreen,
          contentDescription = stringResource(R.string.miniplayer_expand_cd),
          tint = ext.tealAccent,
        )
      }
    }
  }

  if (maximized) {
    // Tela cheia padrão player (YouTube/Samsung/preview de Mídias):
    // toque alterna controles, auto-hide em 3 s tocando, arrastar
    // p/ baixo fecha, pinça/duplo toque zoom (ZoomableMediaBox).
    // Qualidade integral em qualquer aparelho: sem capar vídeo/
    // poster; controles são só transform/alpha (sem blur).
    var controlsVisible by remember { mutableStateOf(true) }
    var controlsEpoch by remember { mutableIntStateOf(0) }
    val isImage = v.mediaType == "image" || onAirMediaItem(s).isImage
    LaunchedEffect(controlsVisible, controlsEpoch, v.playing, isImage) {
      if (controlsVisible && v.playing && !isImage) {
        delay(3_000)
        controlsVisible = false
      }
    }
    fun touchControls() { controlsEpoch++ }
    // Barras da tela cheia no alpha do sistema (0,88; opaco se
    // reduzir transparência) e teto de largura p/ tablet.
    val fsBarColor = Color(0xFF171A1B).copy(alpha = glassAlpha(reduceTransparency))
    // Paisagem baixa: pausa central + pausa da barra duplicavam e
    // apertavam o vídeo — fica só a da barra.
    val lowLandscape = LocalConfiguration.current.screenHeightDp < 480
    Dialog(
      onDismissRequest = { maximized = false },
      properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
      LocalizedSheetContent(context) {
      Box(
        Modifier.fillMaxSize().background(Color(0xFF0E1011)).testTag("miniplayer_fullscreen")
      ) {
        ZoomableMediaBox(
          Modifier.fillMaxSize(),
          onTap = {
            controlsVisible = !controlsVisible
            touchControls()
          },
          onSwipeDown = { maximized = false },
        ) {
          SyncedMutedVideo(host, s, syncedPlayer, Modifier.fillMaxSize())
        }
        // Play/pause grande no centro, junto dos controles.
        AnimatedVisibility(
          visible = controlsVisible && canOperate && !isImage && !lowLandscape,
          enter = fadeIn(tween(QUICK, easing = Ease)) +
            scaleIn(tween(QUICK, easing = Ease), initialScale = 0.85f),
          exit = fadeOut(tween(QUICK, easing = Ease)) +
            scaleOut(tween(QUICK, easing = Ease), targetScale = 0.85f),
          modifier = Modifier.align(Alignment.Center),
        ) {
          Surface(
            shape = RoundedCornerShape(999.dp),
            color = fsBarColor,
            contentColor = Color(0xFFF4F1EA),
            border = glassBorder(onDark = true),
            shadowElevation = 4.dp,
            modifier = Modifier.size(72.dp)
              .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                touchControls()
                onTogglePause()
              }
              .semantics {
                contentDescription = context.str(
                  if (v.playing) R.string.no_air_bar_pause_cd
                  else R.string.no_air_bar_resume_cd
                )
              }
              .testTag("miniplayer_fullscreen_center_pause"),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                if (v.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(36.dp),
              )
            }
          }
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
            Modifier.widthIn(max = 720.dp).fillMaxWidth()
              .statusBarsPadding()
              .padding(horizontal = 12.dp, vertical = 8.dp)
              .clip(RoundedCornerShape(999.dp))
              .background(fsBarColor)
              .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            IconButton(
              onClick = { maximized = false },
              modifier = Modifier.size(48.dp).testTag("miniplayer_fullscreen_close"),
            ) {
              Icon(
                Icons.Rounded.Close,
                contentDescription = context.str(R.string.nav_back_cd),
                tint = Color(0xFFF4F1EA),
              )
            }
            Text(
              v.title.ifBlank { context.str(R.string.phase_media) },
              color = Color(0xFFF4F1EA),
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = MaterialTheme.colorScheme.primary,
              contentColor = bestOnColor(MaterialTheme.colorScheme.primary),
            ) {
              Text(
                context.str(R.string.seal_on_air),
                Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                maxLines = 1,
              )
            }
            MiniPlayerTimeText(
              s,
              clock,
              Modifier.testTag("miniplayer_fullscreen_time"),
              color = Color(0xFFF4F1EA),
            )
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
            Modifier.widthIn(max = 720.dp).fillMaxWidth()
              .padding(
                start = 12.dp,
                end = 12.dp,
                top = 8.dp,
                bottom = systemNavBottomPadding(minGap = 8.dp),
              )
              .clip(RoundedCornerShape(28.dp))
              .background(fsBarColor)
              .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            if (isImage) {
              // Imagem: sem slider/pausa/seek — só ocultar + dica zoom.
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  context.str(R.string.media_zoom_hint),
                  color = Color(0xFFF4F1EA),
                  style = MaterialTheme.typography.bodySmall,
                  modifier = Modifier.weight(1f),
                )
                if (canOperate) {
                  OutlinedButton(
                    onClick = {
                      maximized = false
                      onHideLive()
                    },
                    colors = ButtonDefaults.outlinedButtonColors(
                      contentColor = Color(0xFFF4F1EA)
                    ),
                    border = androidx.compose.foundation.BorderStroke(
                      1.dp, Color(0x66F4F1EA)
                    ),
                    modifier = Modifier.heightIn(min = 48.dp)
                      .testTag("miniplayer_fullscreen_hide"),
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
              }
            } else {
              val effDur = effectiveMediaDurationSeconds(s)
              val pos = clock.mediaPositionSeconds(v.sessionId, v.currentTimeSeconds)
                .coerceIn(0.0, if (effDur > 0) effDur else Double.MAX_VALUE)
              var seekPos by remember(v.sessionId) { mutableStateOf<Float?>(null) }
              var seekHold by remember(v.sessionId) {
                mutableStateOf<Pair<Float, Long>?>(null)
              }
              // Seek pedido e ainda não confirmado: base do próximo
              // ±10/15 e hold do slider (senão o 2º toque rápido
              // repetia o mesmo alvo absoluto = sem efeito, e o
              // slider ficava na posição velha até o state voltar).
              var pendingSeek by remember(v.sessionId) {
                mutableStateOf<Pair<Double, Long>?>(null)
              }
              fun requestSeek(targetSeconds: Double) {
                val target = relativeSeekTargetSeconds(targetSeconds, 0.0, effDur)
                pendingSeek = target to System.currentTimeMillis()
                if (effDur > 0) {
                  seekHold = (target / effDur).toFloat() to System.currentTimeMillis()
                }
                clock.notePendingSeek(v.sessionId, target, v.playing)
                onSeek(target)
              }
              fun requestRelativeSeek(deltaSeconds: Double) {
                // Posição fresca no clique (a da composição tem até
                // 1 s do tick), ou o seek pendente extrapolado.
                val fresh = clock.mediaPositionSeconds(v.sessionId, v.currentTimeSeconds)
                val base = pendingSeekBaseSeconds(
                  pendingSeek?.first, pendingSeek?.second ?: 0L,
                  System.currentTimeMillis(), v.playing, fresh,
                )
                requestSeek(relativeSeekTargetSeconds(base, deltaSeconds, effDur))
              }
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  fmt(pos.toInt().coerceAtLeast(0)),
                  color = Color(0xFFF4F1EA),
                  fontWeight = FontWeight.Bold,
                  style = MaterialTheme.typography.bodyMedium
                    .copy(fontFeatureSettings = "tnum"),
                  modifier = Modifier.testTag("miniplayer_fullscreen_pos"),
                )
                if (effDur > 0) {
                  LaunchedEffect(v.currentTimeSeconds, seekHold) {
                    val hold = seekHold ?: return@LaunchedEffect
                    val serverFrac = (v.currentTimeSeconds / effDur).toFloat()
                    if (kotlin.math.abs(serverFrac - hold.first) < 0.02f) {
                      seekHold = null
                      return@LaunchedEffect
                    }
                    // Libera pelo relógio: currentTimeSeconds é excluído do
                    // visibleChanged da telemetria e pode nunca mudar no
                    // state — sem o delay o hold congelava o slider p/ sempre.
                    delay((hold.second + 4_000L - System.currentTimeMillis()).coerceAtLeast(0L))
                    if (seekHold == hold) seekHold = null
                  }
                  Slider(
                    value = seekPos ?: seekHold?.first
                      ?: (pos / effDur).toFloat().coerceIn(0f, 1f),
                    onValueChange = {
                      seekPos = it
                      touchControls()
                    },
                    onValueChangeFinished = {
                      if (canOperate) seekPos?.let { frac ->
                        requestSeek(frac * effDur)
                      }
                      seekPos = null
                    },
                    enabled = canOperate,
                    colors = SliderDefaults.colors(
                      thumbColor = MaterialTheme.colorScheme.primary,
                      activeTrackColor = MaterialTheme.colorScheme.primary,
                      inactiveTrackColor = Color(0x66F4F1EA),
                      disabledThumbColor = MaterialTheme.colorScheme.primary,
                      disabledActiveTrackColor = MaterialTheme.colorScheme.primary,
                      disabledInactiveTrackColor = Color(0x66F4F1EA),
                    ),
                    modifier = Modifier.weight(1f)
                      .testTag("miniplayer_fullscreen_slider"),
                  )
                } else {
                  Spacer(Modifier.weight(1f))
                }
                Text(
                  if (effDur > 0) fmt(effDur.toInt()) else "--:--",
                  color = Color(0xFFF4F1EA),
                  fontWeight = FontWeight.Bold,
                  style = MaterialTheme.typography.bodyMedium
                    .copy(fontFeatureSettings = "tnum"),
                )
              }
              if (canOperate) {
                Row(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  OutlinedButton(
                    onClick = {
                      touchControls()
                      requestRelativeSeek(-10.0)
                    },
                    colors = ButtonDefaults.outlinedButtonColors(
                      contentColor = Color(0xFFF4F1EA)
                    ),
                    border = androidx.compose.foundation.BorderStroke(
                      1.dp, Color(0x66F4F1EA)
                    ),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                      .testTag("miniplayer_fullscreen_back10"),
                  ) { Text("−10s", maxLines = 1, color = Color(0xFFF4F1EA)) }
                  Button(
                    onClick = {
                      touchControls()
                      onTogglePause()
                    },
                    colors = ButtonDefaults.buttonColors(
                      containerColor = MaterialTheme.colorScheme.primary,
                      contentColor = bestOnColor(MaterialTheme.colorScheme.primary),
                    ),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                      .testTag("miniplayer_fullscreen_pause"),
                  ) {
                    Icon(
                      if (v.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                      contentDescription = stringResource(
                        if (v.playing) R.string.no_air_bar_pause_cd
                        else R.string.no_air_bar_resume_cd
                      ),
                    )
                  }
                  OutlinedButton(
                    onClick = {
                      touchControls()
                      requestRelativeSeek(15.0)
                    },
                    colors = ButtonDefaults.outlinedButtonColors(
                      contentColor = Color(0xFFF4F1EA)
                    ),
                    border = androidx.compose.foundation.BorderStroke(
                      1.dp, Color(0x66F4F1EA)
                    ),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                      .testTag("miniplayer_fullscreen_fwd15"),
                  ) { Text("+15s", maxLines = 1, color = Color(0xFFF4F1EA)) }
                  OutlinedButton(
                    onClick = {
                      maximized = false
                      onHideLive()
                    },
                    colors = ButtonDefaults.outlinedButtonColors(
                      contentColor = Color(0xFFF4F1EA)
                    ),
                    border = androidx.compose.foundation.BorderStroke(
                      1.dp, Color(0x66F4F1EA)
                    ),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                      .testTag("miniplayer_fullscreen_hide"),
                  ) {
                    Icon(
                      Icons.Rounded.VisibilityOff,
                      contentDescription = context.str(R.string.home_hide),
                      tint = Color(0xFFF4F1EA),
                    )
                  }
                }
                // Volume só p/ quem opera (só-ver nem vê o slider).
                if (canOperate && post != null) {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                      Icons.AutoMirrored.Rounded.VolumeUp,
                      contentDescription = stringResource(R.string.media_volume_cd),
                      tint = Color(0xFFF4F1EA),
                    )
                    var vol by remember(v.sessionId) { mutableStateOf<Float?>(null) }
                    var volHold by remember(v.sessionId) {
                      mutableStateOf<Pair<Float, Long>?>(null)
                    }
                    LaunchedEffect(v.volume, volHold) {
                      val hold = volHold ?: return@LaunchedEffect
                      if (kotlin.math.abs(v.volume - hold.first) <= 1f ||
                        System.currentTimeMillis() - hold.second > 4_000L
                      ) volHold = null
                    }
                    Slider(
                      value = vol ?: volHold?.first
                        ?: v.volume.toFloat().coerceIn(0f, 100f),
                      onValueChange = {
                        vol = it
                        touchControls()
                      },
                      onValueChangeFinished = {
                        vol?.let { newVol ->
                          volHold = newVol to System.currentTimeMillis()
                          post(
                            "/api/video",
                            JSONObject().putAll(
                              "action" to "volume",
                              "volume" to newVol.toInt(),
                              "sessionId" to v.sessionId,
                            ),
                            null,
                          )
                        }
                        vol = null
                      },
                      valueRange = 0f..100f,
                      colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = Color(0x66F4F1EA),
                      ),
                      modifier = Modifier.weight(1f),
                    )
                    Text(
                      "${(vol ?: volHold?.first ?: v.volume.toFloat()).toInt()}%",
                      color = Color(0xFFF4F1EA),
                      style = MaterialTheme.typography.labelMedium
                        .copy(fontFeatureSettings = "tnum"),
                    )
                  }
                }
              }
            }
          }
        }
      }
      }
    }
  }
}

/** Folha da minutagem: só ela lê o tick no miniplayer. */
@Composable
private fun MiniPlayerTimeText(
  s: RemoteState,
  clock: LiveClock,
  modifier: Modifier = Modifier,
  color: Color = Color.Unspecified,
) {
  // Imagem não tem posição/minutagem (só vídeo).
  if (s.overlay.video.mediaType == "image" || s.overlay.mode == "image") return
  val dur = effectiveMediaDurationSeconds(s)
  val pos = clock.mediaPositionSeconds(s.overlay.video.sessionId, s.overlay.video.currentTimeSeconds).coerceAtLeast(0.0)
  Text(
    if (dur > 0) "${fmt(pos.toInt())} / ${fmt(dur.toInt())}" else fmt(pos.toInt()),
    fontSize = 12.sp,
    fontWeight = FontWeight.Bold,
    color = if (color == Color.Unspecified) MaterialTheme.colorScheme.onSurface else color,
    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
    maxLines = 1,
    softWrap = false,
    modifier = modifier,
  )
}
