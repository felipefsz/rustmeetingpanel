package com.example.ui.remote

import android.webkit.CookieManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.core.RemoteMediaItem
import com.example.core.RemoteState
import com.example.network.TargetResolver
import com.example.ui.shell.glassBorder
import com.example.ui.shell.glassSurfaceColor
import com.example.ui.str
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.PanelRadius
import com.example.ui.theme.bestOnColor
import kotlinx.coroutines.delay
import org.json.JSONObject

/**
 * Zoom pinch (mídia tela cheia e miniplayer maximizado): pinça 1–5×
 * em volta do centroide, arrastar quando ampliado, duplo toque
 * alterna 1×/2,5× NO PONTO tocado. Bloco 16: toque simples
 * ([onTap], alternar controles) e arrastar-pra-baixo ([onSwipeDown],
 * fechar) vivem AQUI, no mesmo dono dos gestos — antes o pai tinha
 * clickable+drag próprios brigando: duplo toque também alternava os
 * controles 2×, e o drag de fechar disputava com o pan ampliado
 * (gate via estado assíncrono do pai). Ampliado: toque simples e
 * swipe-down desligados, pan é do zoom.
 */
@Composable
internal fun ZoomableMediaBox(
  modifier: Modifier = Modifier,
  onZoomed: (Boolean) -> Unit = {},
  onTap: (() -> Unit)? = null,
  onSwipeDown: (() -> Unit)? = null,
  content: @Composable () -> Unit,
) {
  val context = LocalContext.current
  var scale by remember { mutableFloatStateOf(1f) }
  var offset by remember { mutableStateOf(Offset.Zero) }
  var boxSize by remember { mutableStateOf(IntSize.Zero) }
  fun clampOffset(o: Offset, sc: Float): Offset {
    // Pan maximo = metade do excedente; alem disso a midia sai da tela.
    val maxX = boxSize.width * (sc - 1f) / 2f
    val maxY = boxSize.height * (sc - 1f) / 2f
    return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
  }
  fun setScale(sc: Float, focal: Offset? = null) {
    val target = sc.coerceIn(1f, 5f)
    offset =
      when {
        target <= 1.01f -> Offset.Zero
        focal != null -> {
          // Mantém o ponto tocado sob o dedo: off = (centro-ponto)*(s-1).
          val center = Offset(boxSize.width / 2f, boxSize.height / 2f)
          clampOffset((center - focal) * (target - 1f), target)
        }
        else -> clampOffset(offset, target)
      }
    scale = target
  }
  LaunchedEffect(scale > 1.01f) { onZoomed(scale > 1.01f) }
  val state = rememberTransformableState { centroid, zoomChange, panChange, _ ->
    val newScale = (scale * zoomChange).coerceIn(1f, 5f)
    val center = Offset(boxSize.width / 2f, boxSize.height / 2f)
    // Zoom em volta do centroide (antes ignorado: a mídia "pulava"
    // p/ o centro ao pinçar fora dele).
    val focalShift = (centroid - center) * (1f - zoomChange)
    scale = newScale
    offset =
      if (newScale <= 1.01f) Offset.Zero
      else clampOffset(offset + panChange + focalShift, newScale)
  }
  Box(
    modifier
      .onSizeChanged { boxSize = it }
      // canPan=false em 1x: arrastar-pra-baixo/toque nao sao
      // consumidos pelo zoom.
      .transformable(state, canPan = { scale > 1.01f })
      .pointerInput(onTap != null) {
        detectTapGestures(
          onTap = { if (scale <= 1.01f) onTap?.invoke() },
          onDoubleTap = { pos ->
            if (scale > 1.01f) setScale(1f) else setScale(2.5f, focal = pos)
          },
        )
      }
      .pointerInput(onSwipeDown != null) {
        if (onSwipeDown == null) return@pointerInput
        var totalDrag = 0f
        detectVerticalDragGestures(
          onDragStart = { totalDrag = 0f },
          onVerticalDrag = { change, dragAmount ->
            // Ampliado, o arrasto é pan do zoom — nunca fecha.
            if (scale > 1.01f) return@detectVerticalDragGestures
            totalDrag += dragAmount
            change.consume()
          },
          onDragEnd = { if (totalDrag > 120f && scale <= 1.01f) onSwipeDown() },
        )
      }
      .semantics {
        contentDescription = context.str(R.string.media_zoom_hint)
        customActions =
          listOf(
            CustomAccessibilityAction(context.str(R.string.media_zoom_in_cd)) {
              setScale(scale * 1.5f); true
            },
            CustomAccessibilityAction(context.str(R.string.media_zoom_out_cd)) {
              setScale(scale / 1.5f); true
            },
            CustomAccessibilityAction(context.str(R.string.media_zoom_reset_cd)) {
              setScale(1f); true
            },
          )
      }
      .testTag("media_zoomable"),
    contentAlignment = Alignment.Center,
  ) {
    Box(
      Modifier.fillMaxSize().graphicsLayer(
        scaleX = scale,
        scaleY = scale,
        translationX = offset.x,
        translationY = offset.y,
      )
    ) { content() }
  }
}

/** Item sintético da mídia no ar p/ reusar o preview com cache. */
internal fun onAirMediaItem(s: RemoteState): RemoteMediaItem {
  val v = s.overlay.video
  val item =
    s.mergedMediaItems().firstOrNull { it.sourceId == v.sourceId || it.id == v.sourceId }
  if (item != null) return item
  return RemoteMediaItem(
    id = v.sourceId,
    sourceId = v.sourceId,
    title = v.title,
    name = v.title,
    partTitle = "",
    partId = v.partId,
    sectionKey = v.sectionKey,
    role = "",
    type = v.mediaType.ifBlank { "video" },
    url = v.url,
    videoUrl = v.url,
    poster = v.poster,
    durationSeconds = v.durationSeconds.toInt(),
    number = 0,
    occurrence = 0,
    available = true,
    official = false,
    sortOrder = 0.0,
    sourceOrder = 0.0,
    scope = "",
    meetingType = "",
    profileId = "",
    raw = JSONObject(),
  )
}

private fun absoluteMediaUrl(host: String, raw: String): String =
  when {
    raw.startsWith("http://") || raw.startsWith("https://") -> raw
    raw.startsWith("/") -> "http://$host:${TargetResolver.SERVER_PORT}$raw"
    raw.isBlank() -> ""
    else -> "http://$host:${TargetResolver.SERVER_PORT}/$raw"
  }

/**
 * Vídeo no miniplayer/maximizado com Media3 ExoPlayer (padrão
 * Google/YouTube/Samsung; Meta/WhatsApp seguem o mesmo desenho):
 * UMA instância por sessão, poster primeiro até o 1º frame, mudo
 * (áudio é do overlay), cookie de sessão no /cache, erro cai no
 * poster sem fechar o app, pausa fora de tela e release no dispose.
 * Sincronizado com a minutagem "No ar" (seek se deriva > 2 s).
 */
@Composable
internal fun SyncedMutedVideo(
  host: String,
  s: RemoteState,
  clock: LiveClock,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val v = s.overlay.video
  val item =
    remember(v.sessionId, v.sourceId, v.url, v.title, v.poster) { onAirMediaItem(s) }
  val url = absoluteMediaUrl(host, v.url)
  // Sessão otimista (preview-video-*) pode trazer URL finder/HTML
  // ainda não resolvida: espera a sessão real do servidor.
  val playable =
    !item.isImage && url.startsWith("http") && !url.contains("preview://") &&
      !v.sessionId.startsWith("preview-") && !url.contains("lank=")
  Box(modifier.background(Color(0xFF0E1011)), contentAlignment = Alignment.Center) {
    MediaPreviewImage(host, item)
    if (playable) {
      var attempt by remember(v.sessionId, url) { mutableStateOf(0) }
      var failed by remember(v.sessionId, url, attempt) { mutableStateOf(false) }
      // Blip de Wi-Fi não condena a sessão: tenta de novo com espera.
      LaunchedEffect(failed, attempt) {
        if (failed && attempt < 3) {
          delay(3_000L * (attempt + 1))
          attempt += 1
        }
      }
      var firstFrame by remember(v.sessionId, url) { mutableStateOf(false) }
      val player =
        remember(v.sessionId, url, attempt) {
          runCatching {
            val origin = "http://$host:${TargetResolver.SERVER_PORT}"
            // Cookie SÓ p/ o PC pareado (/cache local); URL externa
            // (CDN) nunca recebe a sessão.
            val cookie =
              if (url.startsWith("$origin/")) CookieManager.getInstance().getCookie(origin)
              else null
            val httpFactory =
              androidx.media3.datasource.DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
            if (!cookie.isNullOrBlank()) {
              httpFactory.setDefaultRequestProperties(mapOf("Cookie" to cookie))
            }
            androidx.media3.exoplayer.ExoPlayer.Builder(context)
              .setMediaSourceFactory(
                androidx.media3.exoplayer.source.DefaultMediaSourceFactory(context)
                  .setDataSourceFactory(httpFactory)
              )
              .build()
              .apply {
                volume = 0f
                setMediaItem(androidx.media3.common.MediaItem.fromUri(url))
                val posMs = (clock.mediaPositionSeconds(v.currentTimeSeconds) * 1000).toLong()
                if (posMs > 0) seekTo(if (v.durationSeconds > 0) posMs.coerceAtMost((v.durationSeconds * 1000).toLong()) else posMs)
                playWhenReady = v.playing || v.desiredPlaying
                prepare()
              }
          }.getOrElse { null }
        }
      if (player != null && !failed) {
        DisposableEffect(player) {
          val listener =
            object : androidx.media3.common.Player.Listener {
              override fun onPlayerError(
                error: androidx.media3.common.PlaybackException
              ) {
                failed = true
              }

              override fun onRenderedFirstFrame() {
                firstFrame = true
              }
            }
          player.addListener(listener)
          onDispose {
            player.removeListener(listener)
            player.release()
          }
        }
        // Play/pause segue o servidor; fora de tela (lifecycle) pausa.
        val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner, player) {
          val observer =
            androidx.lifecycle.LifecycleEventObserver { _, event ->
              if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) player.pause()
              if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                player.playWhenReady = v.playing || v.desiredPlaying
              }
            }
          lifecycleOwner.lifecycle.addObserver(observer)
          onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
        LaunchedEffect(player, v.playing, v.desiredPlaying) {
          player.playWhenReady = v.playing || v.desiredPlaying
        }
        // Re-sincroniza a minutagem com o No ar (deriva > 2 s).
        LaunchedEffect(player, v.sessionId, v.playing) {
          while (true) {
            delay(2_000)
            val targetMs = (clock.mediaPositionSeconds(v.currentTimeSeconds) * 1000).toLong()
            if (
              player.duration > 0 &&
                kotlin.math.abs(player.currentPosition - targetMs) > 2_000
            ) {
              player.seekTo(targetMs.coerceIn(0, player.duration))
            }
          }
        }
        AndroidView(
          factory = { ctx ->
            androidx.media3.ui.PlayerView(ctx).apply {
              this.player = player
              useController = false
              setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
            }
          },
          onRelease = { it.player = null },
          modifier =
            Modifier.fillMaxSize()
              .graphicsLayer(alpha = if (firstFrame) 1f else 0f)
              .testTag("miniplayer_video"),
        )
      }
    }
  }
}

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
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val v = s.overlay.video
  var maximized by remember { mutableStateOf(false) }

  Surface(
    shape = RoundedCornerShape(22.dp),
    color = glassSurfaceColor(reduceTransparency),
    contentColor = MaterialTheme.colorScheme.onSurface,
    border = glassBorder(),
    shadowElevation = 6.dp,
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
            remember(v.sessionId, v.sourceId, v.url) { onAirMediaItem(s) },
          )
        } else {
          SyncedMutedVideo(host, s, clock, Modifier.fillMaxSize())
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
    Dialog(
      onDismissRequest = { maximized = false },
      properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
      Box(
        Modifier.fillMaxSize().background(Color(0xFF0E1011)).testTag("miniplayer_fullscreen")
      ) {
        ZoomableMediaBox(Modifier.fillMaxSize()) {
          SyncedMutedVideo(host, s, clock, Modifier.fillMaxSize())
        }
        Row(
          Modifier.align(Alignment.TopCenter).fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0x99171A1B))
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
          MiniPlayerTimeText(
            s,
            clock,
            Modifier.testTag("miniplayer_fullscreen_time"),
            color = Color(0xFFF4F1EA),
          )
        }
        run {
          Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
              .navigationBarsPadding()
              .padding(horizontal = 12.dp, vertical = 8.dp)
              .clip(RoundedCornerShape(999.dp))
              .background(Color(0xCC171A1B))
              .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (canOperate) FilledTonalIconButton(
              onClick = onTogglePause,
              modifier = Modifier.size(52.dp).testTag("miniplayer_fullscreen_pause"),
            ) {
              Icon(
                if (v.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = stringResource(
                  if (v.playing) R.string.no_air_bar_pause_cd else R.string.no_air_bar_resume_cd
                ),
              )
            }
            Text(
              context.str(R.string.media_zoom_hint),
              color = Color(0xFFF4F1EA),
              style = MaterialTheme.typography.bodySmall,
            )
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
  val dur = effectiveMediaDurationSeconds(s)
  val pos = clock.mediaPositionSeconds(s.overlay.video.currentTimeSeconds).coerceAtLeast(0.0)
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
