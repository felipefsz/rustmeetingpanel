package com.example.ui.remote

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.RemoteMediaItem
import com.example.core.RemoteState
import com.example.core.RemoteVideo
import com.example.core.mediaItemMatchesOnAir
import com.example.ui.LocalizedSheetContent
import com.example.ui.shell.glassAlpha
import com.example.ui.str
import com.example.ui.theme.bestOnColor
import kotlinx.coroutines.delay
import org.json.JSONObject

/**
 * Preview maximizado de mídia (tela cheia), isolado de [MediaTab]
 * sem alterar comportamento (modularização 7/8): mesmo gate, mesma
 * ordem de composição no chamador, `remember` nos mesmos níveis —
 * estado efêmero por abertura e seek/volume por sessão. As
 * confirmações ao vivo voltam por callback p/ o tipo privado
 * `LiveMediaConfirm` continuar fechado na aba.
 */
@Composable
internal fun MediaPreviewOverlay(
  fullscreenPreview: Boolean,
  fullscreenItem: RemoteMediaItem?,
  selected: RemoteMediaItem?,
  s: RemoteState,
  video: RemoteVideo,
  anyOnAir: Boolean,
  imageOnAir: Boolean,
  clock: LiveClock,
  host: String,
  canOperate: Boolean,
  reduceTransparency: Boolean,
  post: Poster,
  onDismiss: () -> Unit,
  onRequestHideLive: (String) -> Unit,
  onRequestSwapLive: (String, RemoteMediaItem) -> Unit,
  onPlayItem: (RemoteMediaItem) -> Unit,
) {
  val context = LocalContext.current
  // Preview maximizado (tela cheia, igual painel): toque no preview ou
  // botão ⛶ abre; sair fácil — voltar, botão fechar, arrastar p/ baixo
  // ou toque alterna controles. Tempo/controles na mesma âncora única.
  val fullscreenSel = if (fullscreenPreview) fullscreenItem ?: selected else null
  if (fullscreenSel != null) {
    // Foto/mídia fixada na abertura: SSE/seleção não trocam o preview.
    val sel = fullscreenSel
    val selOnAir = anyOnAir && mediaItemMatchesOnAir(video.sourceId, sel)
    var controlsVisible by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    val fsBarColor = Color(0xFF171A1B).copy(alpha = glassAlpha(reduceTransparency))
    androidx.compose.ui.window.Dialog(
      onDismissRequest = { onDismiss() },
      properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
      LocalizedSheetContent(context) {
      Box(
        Modifier.fillMaxSize().background(Color(0xFF0E1011))
          .testTag("media_preview_fullscreen"),
      ) {
        // Gestos num dono só (bloco 16): toque alterna controles,
        // duplo toque/pinça zoom, arrastar-pra-baixo fecha — sem o
        // clickable+drag do pai brigando com o zoom.
        ZoomableMediaBox(
          Modifier.fillMaxSize(),
          onZoomed = { zoomed = it },
          onTap = { controlsVisible = !controlsVisible },
          onSwipeDown = { onDismiss() },
        ) {
          MediaPreviewImage(host, sel)
        }
        AnimatedVisibility(
          visible = controlsVisible,
          enter = fadeIn(tween(QUICK, easing = Ease)),
          exit = fadeOut(tween(QUICK, easing = Ease)),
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
              onClick = { onDismiss() },
              modifier = Modifier.size(48.dp).testTag("media_preview_fullscreen_close"),
            ) {
              Icon(
                Icons.Rounded.Close,
                contentDescription = context.str(R.string.nav_back_cd),
                tint = Color(0xFFF4F1EA),
              )
            }
            Text(
              sel.title.ifBlank { sel.name },
              color = Color(0xFFF4F1EA),
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
            if (selOnAir) {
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
                )
              }
            }
          }
        }
        AnimatedVisibility(
          visible = controlsVisible,
          enter = fadeIn(tween(QUICK, easing = Ease)),
          exit = fadeOut(tween(QUICK, easing = Ease)),
          modifier = Modifier.align(Alignment.BottomCenter),
        ) {
          Column(
            Modifier.widthIn(max = 720.dp).fillMaxWidth()
              .navigationBarsPadding()
              .padding(horizontal = 12.dp, vertical = 8.dp)
              .clip(RoundedCornerShape(28.dp))
              .background(fsBarColor)
              .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            if (selOnAir) {
              val effDur = if (imageOnAir) 0.0 else effectiveMediaDurationSeconds(s)
              val pos = clock.mediaPositionSeconds(video.sessionId, video.currentTimeSeconds)
                .coerceIn(0.0, if (effDur > 0) effDur else Double.MAX_VALUE)
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                if (!imageOnAir) {
                  Text(
                    if (effDur > 0) "${fmt(pos.toInt().coerceAtLeast(0))} / ${fmt(effDur.toInt())}"
                    else fmt(pos.toInt().coerceAtLeast(0)),
                    color = Color(0xFFF4F1EA),
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    modifier = Modifier.testTag("media_fullscreen_time"),
                  )
                }
                if (effDur > 0) {
                  var seekPos by remember(video.sessionId) { mutableStateOf<Float?>(null) }
                  var seekHold by remember(video.sessionId) {
                    mutableStateOf<Pair<Float, Long>?>(null)
                  }
                  LaunchedEffect(video.currentTimeSeconds, seekHold) {
                    val hold = seekHold ?: return@LaunchedEffect
                    val serverFrac = (video.currentTimeSeconds / effDur).toFloat()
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
                    onValueChange = { seekPos = it },
                    onValueChangeFinished = {
                      if (canOperate) seekPos?.let { frac ->
                        seekHold = frac to System.currentTimeMillis()
                        clock.notePendingSeek(video.sessionId, frac * effDur, video.playing)
                        post(
                          "/api/video",
                          JSONObject().putAll(
                            "action" to "seek",
                            "position" to frac * effDur,
                            "sessionId" to video.sessionId,
                          ),
                          null,
                        )
                      }
                      seekPos = null
                    },
                    enabled = canOperate,
                    modifier = Modifier.weight(1f),
                  )
                }
              }
              if (canOperate) {
                Row(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  if (!imageOnAir) {
                  OutlinedButton(
                    onClick = {
                      val target =
                        (clock.mediaPositionSeconds(video.sessionId, video.currentTimeSeconds) - 10)
                          .coerceAtLeast(0.0)
                      clock.notePendingSeek(video.sessionId, target, video.playing)
                      post(
                        "/api/video",
                        JSONObject().putAll(
                          "action" to "seek",
                          "position" to target,
                          "sessionId" to video.sessionId,
                        ),
                        null,
                      )
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                  ) { Text("−10s", maxLines = 1, color = Color(0xFFF4F1EA)) }
                  Button(
                    onClick = {
                      post(
                        "/api/video",
                        JSONObject().putAll(
                          "action" to if (video.playing) "pause" else "resume",
                          "sessionId" to video.sessionId,
                        ),
                        null,
                      )
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                      .testTag("media_fullscreen_play_pause"),
                  ) {
                    Icon(
                      if (video.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                      contentDescription = stringResource(
                        if (video.playing) R.string.no_air_bar_pause_cd
                        else R.string.no_air_bar_resume_cd
                      ),
                    )
                  }
                  OutlinedButton(
                    onClick = {
                      val target =
                        clock.mediaPositionSeconds(video.sessionId, video.currentTimeSeconds) + 15
                      clock.notePendingSeek(video.sessionId, target, video.playing)
                      post(
                        "/api/video",
                        JSONObject().putAll(
                          "action" to "seek",
                          "position" to target,
                          "sessionId" to video.sessionId,
                        ),
                        null,
                      )
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                  ) { Text("+15s", maxLines = 1, color = Color(0xFFF4F1EA)) }
                  }
                  OutlinedButton(
                    onClick = {
                      onDismiss()
                      onRequestHideLive(video.title.ifBlank { context.str(R.string.phase_media) })
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                  ) {
                    Icon(
                      Icons.Rounded.Stop,
                      contentDescription = context.str(R.string.media_stop_cd),
                      tint = Color(0xFFF4F1EA),
                    )
                  }
                }
                if (!imageOnAir) Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(
                    Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = stringResource(R.string.media_volume_cd),
                    tint = Color(0xFFF4F1EA),
                  )
                  var vol by remember(video.sessionId) { mutableStateOf<Float?>(null) }
                  var volHold by remember(video.sessionId) {
                    mutableStateOf<Pair<Float, Long>?>(null)
                  }
                  LaunchedEffect(video.volume, volHold) {
                    val hold = volHold ?: return@LaunchedEffect
                    if (kotlin.math.abs(video.volume - hold.first) <= 1f ||
                      System.currentTimeMillis() - hold.second > 4_000L
                    ) volHold = null
                  }
                  Slider(
                    value = vol ?: volHold?.first ?: video.volume.toFloat().coerceIn(0f, 100f),
                    onValueChange = { vol = it },
                    onValueChangeFinished = {
                      vol?.let { v ->
                        volHold = v to System.currentTimeMillis()
                        post(
                          "/api/video",
                          JSONObject().putAll(
                            "action" to "volume",
                            "volume" to v.toInt(),
                            "sessionId" to video.sessionId,
                          ),
                          null,
                        )
                      }
                      vol = null
                    },
                    valueRange = 0f..100f,
                    enabled = canOperate,
                    modifier = Modifier.weight(1f),
                  )
                  Text(
                    "${(vol ?: volHold?.first ?: video.volume.toFloat()).toInt()}%",
                    color = Color(0xFFF4F1EA),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                  )
                }
              }
            } else {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                if (sel.durationSeconds > 0) {
                  Text(
                    fmt(sel.durationSeconds),
                    color = Color(0xFFF4F1EA),
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                  )
                }
                Spacer(Modifier.weight(1f))
                if (canOperate) {
                  Button(
                    onClick = {
                      onDismiss()
                      if (anyOnAir) {
                        onRequestSwapLive(
                          video.title.ifBlank { context.str(R.string.phase_media) },
                          sel,
                        )
                      } else {
                        onPlayItem(sel)
                      }
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                      .testTag("media_fullscreen_show"),
                  ) { Text(context.str(R.string.media_show_obs)) }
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
