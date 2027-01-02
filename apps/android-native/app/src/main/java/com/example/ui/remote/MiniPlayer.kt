package com.example.ui.remote

import android.webkit.CookieManager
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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.platform.LocalConfiguration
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
import com.example.core.MEDIA_SEEK_DRIFT_MS
import com.example.core.mediaAnchorBaseMs
import com.example.core.mediaExtrapolates
import com.example.core.pendingSeekBaseSeconds
import com.example.core.playbackSpeedForDrift
import com.example.core.relativeSeekTargetSeconds
import com.example.network.TargetResolver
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
    // Lambda de camada: scale/offset lidos só no desenho — como
    // valores, cada frame da pinça recompunha vídeo + controles.
    Box(
      Modifier.fillMaxSize().graphicsLayer {
        scaleX = scale
        scaleY = scale
        translationX = offset.x
        translationY = offset.y
      }
    ) { content() }
  }
}

/** Item sintético da mídia no ar p/ reusar o preview com cache. */
internal fun onAirMediaItem(s: RemoteState): RemoteMediaItem {
  val v = s.overlay.video
  val item =
    s.mergedMediaItems().firstOrNull { it.sourceId == v.sourceId || it.id == v.sourceId }
  // Pôster JW resolvido pelo servidor (v.poster) quando o item da
  // biblioteca veio sem pôster — antes a thumb ficava vazia.
  if (item != null) return item.copy(poster = item.poster.ifBlank { v.poster })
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
 * Player ÚNICO do miniplayer (thumb e tela cheia reusam a mesma
 * instância: maximizar só troca a PlayerView de lugar, sem novo
 * prepare/rebuffer). Estado vive na barra, que continua composta
 * com o diálogo de tela cheia aberto.
 */
internal class SyncedPlayerHolder {
  var player by mutableStateOf<androidx.media3.exoplayer.ExoPlayer?>(null)
  var failed by mutableStateOf(false)
  var firstFrame by mutableStateOf(false)
  var playable by mutableStateOf(false)
  var attempt by mutableStateOf(0)
  var sessionKey: String = ""
  var seekPending: Boolean = false
}

@Composable
internal fun rememberSyncedMutedPlayer(
  host: String,
  s: RemoteState,
  clock: LiveClock,
  // Servidor alcançável (SSE/polling vivos). DOWN: pausa e congela —
  // antes o state velho mantinha playing=true e o vídeo tocava até o
  // fim sem servidor (bloco 22).
  live: Boolean = true,
): SyncedPlayerHolder {
  val context = LocalContext.current
  val v = s.overlay.video
  val holder = remember { SyncedPlayerHolder() }
  val item =
    remember(v.sessionId, v.sourceId, v.url, v.title, v.poster) { onAirMediaItem(s) }
  val url = absoluteMediaUrl(host, v.url)
  // Sessão otimista (preview-video-*) pode trazer URL finder/HTML
  // ainda não resolvida: espera a sessão real do servidor.
  val playable =
    !item.isImage && url.startsWith("http") && !url.contains("preview://") &&
      !url.contains("lank=") &&
      // Otimista com URL direta já toca (bloco 23): esperar a sessão
      // real deixava só pôster por segundos. Finder (lank=) continua fora.
      (!v.sessionId.startsWith("preview-") || url.contains("/cache/") ||
        url.substringBefore('?').let { it.endsWith(".mp4") || it.endsWith(".m4v") || it.endsWith(".webm") })
  SideEffect { holder.playable = playable }
  // Nova sessão/URL zera tentativa/frame antes de criar o player
  // (mesma sessão maximizando, não — é o mesmo player).
  val sessionKey = "${v.sessionId}|$url"
  if (holder.sessionKey != sessionKey) {
    val sameUrl = holder.sessionKey.substringAfter('|', "") == url
    holder.sessionKey = sessionKey
    // Mesma URL, sessão nova (real pós-otimista ou replay): player
    // fica (sem rebuffer), mas falha/frame resetam e o loop busca a
    // âncora — senão replay nascia no fim e falha condenava a real.
    if (!sameUrl || holder.failed) {
      holder.attempt = 0
      holder.failed = false
      holder.firstFrame = false
    }
    holder.seekPending = true
  }
  // Blip de Wi-Fi não condena a sessão: tenta de novo com espera.
  LaunchedEffect(holder.failed, holder.attempt, live) {
    if (live && holder.failed && holder.attempt < 3) {
      delay(if (holder.attempt == 0) 800L else 3_000L * holder.attempt)
      holder.firstFrame = false
      holder.attempt += 1
      holder.failed = false
    }
  }
  val player =
    if (!playable) {
      null
    } else {
      remember(url, holder.attempt) {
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
            // Buffer enxuto (celular simples): menos RAM/rede à frente,
            // resolução integral — sem capar qualidade.
            .setLoadControl(
              androidx.media3.exoplayer.DefaultLoadControl.Builder()
                .setBufferDurationsMs(8_000, 20_000, 1_000, 2_000)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
            )
            .build()
            .apply {
              volume = 0f
              // Mudo de verdade: sem decodificar a track de áudio
              // (áudio é do overlay) — CPU/bateria em aparelho simples.
              trackSelectionParameters =
                trackSelectionParameters.buildUpon()
                  .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_AUDIO, true)
                  .build()
              // 1ª carga já na posição da âncora EXTRAPOLADA
              // (currentTime @ telemetryAt -> serverNow): a âncora do
              // LiveClock pode ainda não ter reconciliado nesta
              // composição e o fallback cru nascia até ~5 s atrás
              // (heartbeat do dono) + tempo de carga (bloco 22).
              val posMs =
                maxOf(
                  (clock.mediaPositionSeconds(v.sessionId, v.currentTimeSeconds) * 1000).toLong(),
                  mediaAnchorBaseMs(
                    v.currentTimeSeconds, v.telemetryAtMs, s.serverNowMs,
                    mediaExtrapolates(v.playing, v.status),
                  ),
                )
              val startMs =
                if (v.durationSeconds > 0)
                  posMs.coerceIn(0L, (v.durationSeconds * 1000).toLong())
                else posMs.coerceAtLeast(0L)
              setMediaItem(androidx.media3.common.MediaItem.fromUri(url), startMs)
              playWhenReady = live && (v.playing || v.desiredPlaying)
              prepare()
            }
        }.getOrElse { null }
      }
    }
  holder.player = player
  if (player != null) {
    val playingNow by rememberUpdatedState(live && (v.playing || v.desiredPlaying))
    val liveNow by rememberUpdatedState(live)
    // Reprodução confirmada pelo dono (igual ao painel): só então a
    // âncora anda e o player persegue; em loading a posição do
    // servidor está congelada e persegui-la gerava seek p/ trás.
    val confirmedNow by rememberUpdatedState(mediaExtrapolates(v.playing, v.status))
    val sessionNow by rememberUpdatedState(v.sessionId)
    val serverSecondsNow by rememberUpdatedState(v.currentTimeSeconds)
    val seekRevisionNow by rememberUpdatedState(v.seekRevision)
    DisposableEffect(player) {
      val listener =
        object : androidx.media3.common.Player.Listener {
          override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            holder.failed = true
          }

          override fun onRenderedFirstFrame() {
            holder.firstFrame = true
          }

        }
      player.addListener(listener)
      onDispose {
        player.removeListener(listener)
        player.release()
        if (holder.player === player) holder.player = null
      }
    }
    // Play/pause segue o servidor; fora de tela (lifecycle) pausa.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, player) {
      val observer =
        androidx.lifecycle.LifecycleEventObserver { _, event ->
          if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) player.pause()
          if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME &&
            player.playbackState != androidx.media3.common.Player.STATE_ENDED
          ) {
            // ENDED terminal: playWhenReady aqui reiniciaria do 0.
            player.playWhenReady = playingNow
          }
        }
      lifecycleOwner.lifecycle.addObserver(observer)
      onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(player, playingNow) {
      if (player.playbackState != androidx.media3.common.Player.STATE_ENDED) {
        player.playWhenReady = playingNow
      }
      if (!playingNow) player.setPlaybackSpeed(1.0f)
    }
    // Sincronia fina, checagem 250 ms (bloco 20): deriva pequena
    // corrige na velocidade (deadband 100 ms, nudge 3–8% mudo);
    // seek p/ deriva > 600 ms (limiar do seguidor no painel),
    // antes > 1,5 s + teto 5% levava ~20 s p/ convergir o buffer
    // inicial. Anti-loop em celular simples (crítico UX): seek
    // exige 2 checagens seguidas acima do limiar (ou > 1,2 s de
    // imediato), cooldown de 4 s entre seeks e alvo além do
    // buffered só acelera (seek fora do buffer = rebuffer = nova
    // deriva = loop). Pausado: seek exato se fora > 200 ms.
    LaunchedEffect(player) {
      var overThresholdChecks = 0
      var lastSeekAtMs = 0L
      var wasConfirmed = false
      var appliedSeekRevision = seekRevisionNow
      // STATE_ENDED é terminal nesta sessão (igual overlay/painel):
      // drift/âncora/pausa NÃO seekam p/ fora do fim (replay da
      // cauda/inteiro); só seek explícito (seekRevision nova) sai.
      var endedTerminal = false
      var endedSession = ""
      while (true) {
        delay(250)
        // Sem servidor: pausa, não persegue âncora velha e arma o
        // join-seek único p/ quando voltar (bloco 22).
        if (!liveNow) {
          if (player.playWhenReady) player.pause()
          wasConfirmed = false
          overThresholdChecks = 0
          continue
        }
        val anchorMs =
          (clock.mediaPositionSeconds(sessionNow, serverSecondsNow) * 1000).toLong()
            .coerceAtLeast(0L)
        val targetMs =
          if (player.duration > 0) anchorMs.coerceIn(0L, player.duration) else anchorMs
        // Seek EXPLÍCITO do operador (seekRevision mudou) fura os
        // gates anti-loop abaixo (cooldown 8 s, 4 checagens, alvo
        // dentro do buffer): +15 p/ região sem buffer nunca seekava
        // e só a velocidade (+8%) perseguia — avançar "sem efeito"
        // por minutos; o 2º seek dentro do cooldown idem. Também
        // fura o continue de buffering: seekTo durante buffering
        // retargeta o ExoPlayer (seek anterior ainda carregando).
        if (seekRevisionNow != appliedSeekRevision) {
          appliedSeekRevision = seekRevisionNow
          overThresholdChecks = 0
          lastSeekAtMs = android.os.SystemClock.elapsedRealtime()
          // Seek explícito é a ÚNICA saída do fim: seeka mesmo
          // dentro de 250 ms (senão o ENDED fica preso no fim).
          if (endedTerminal ||
            player.playbackState == androidx.media3.common.Player.STATE_ENDED ||
            kotlin.math.abs(player.currentPosition - targetMs) > 250L
          ) {
            endedTerminal = false
            player.setPlaybackSpeed(1.0f)
            player.seekTo(targetMs)
          }
          if (player.duration <= 0 ||
            player.playbackState == androidx.media3.common.Player.STATE_BUFFERING ||
            player.playbackState == androidx.media3.common.Player.STATE_IDLE
          ) continue
        }
        if (player.playbackState == androidx.media3.common.Player.STATE_ENDED &&
          !endedTerminal
        ) {
          endedTerminal = true
          endedSession = sessionNow
        }
        // Sessão nova (operador deu play de novo na mesma URL:
        // seekRevision nasce 0 igual à anterior) também sai do fim;
        // o seekPending da troca de sessão pousa na âncora.
        if (endedTerminal && sessionNow != endedSession) {
          endedTerminal = false
        }
        if (endedTerminal) {
          // Terminal: segura no fim até seekRevision explícita ou
          // o servidor fechar a sessão (player novo). Sem perseguir
          // âncora, sem playWhenReady ressuscitando o replay.
          overThresholdChecks = 0
          wasConfirmed = false
          player.setPlaybackSpeed(1.0f)
          continue
        }
        // Buffering: a posição local congela por rede, não por
        // deriva — corrigir aqui virava seek em loop.
        if (player.duration <= 0 ||
          player.playbackState == androidx.media3.common.Player.STATE_BUFFERING ||
          player.playbackState == androidx.media3.common.Player.STATE_IDLE
        ) continue
        val driftMs = player.currentPosition - targetMs
        if (holder.seekPending) {
          holder.seekPending = false
          if (kotlin.math.abs(driftMs) > 250L &&
            (driftMs > 0 || targetMs <= player.bufferedPosition - 2_000L)
          ) {
            player.setPlaybackSpeed(1.0f)
            player.seekTo(targetMs)
            continue
          }
        }
        if (!playingNow) {
          overThresholdChecks = 0
          if (kotlin.math.abs(driftMs) > 200L) {
            player.setPlaybackSpeed(1.0f)
            player.seekTo(targetMs)
          }
          continue
        }
        // Dono não confirmou (loading/paused/awaiting-autoplay):
        // âncora congelada de propósito e o app SEGURA nela, sem
        // prazo. A soltura após 6 s (bloco 23) fazia o app rodar
        // sem o overlay rodar, o painel contar junto e o clique
        // na aba do overlay "reiniciar" tudo p/ a âncora velha.
        // Espelho exato: só anda quando o dono anda; seek exato
        // enquanto segurado se a âncora mover (seek do operador).
        if (playingNow && !confirmedNow && holder.firstFrame) {
          if (player.playWhenReady) player.pause()
          player.setPlaybackSpeed(1.0f)
          if (kotlin.math.abs(driftMs) > 250L) player.seekTo(targetMs)
          wasConfirmed = false
          overThresholdChecks = 0
          continue
        }
        if (playingNow && !player.playWhenReady) player.playWhenReady = true
        if (!player.playWhenReady) continue
        if (!confirmedNow) continue
        val nowMs = android.os.SystemClock.elapsedRealtime()
        // Confirmação acabou de chegar (overlay saiu do loading):
        // join-seek se fora > 250 ms, sem esperar a velocidade.
        if (!wasConfirmed && kotlin.math.abs(driftMs) > 250L &&
          nowMs - lastSeekAtMs >= 8_000L &&
          (driftMs > 0 || targetMs <= player.bufferedPosition - 2_000L)
        ) {
          wasConfirmed = true
          lastSeekAtMs = nowMs
          player.setPlaybackSpeed(1.0f)
          player.seekTo(targetMs)
          continue
        }
        // Sem gate (alvo fora do buffer): não seeka p/ rebuffer;
        // wasConfirmed fica false e tenta de novo quando o buffer
        // cobrir, corrigindo na velocidade enquanto isso.
        if (wasConfirmed || kotlin.math.abs(driftMs) <= 250L) wasConfirmed = true
        val wantSeek = kotlin.math.abs(driftMs) > MEDIA_SEEK_DRIFT_MS
        overThresholdChecks = if (wantSeek) overThresholdChecks + 1 else 0
        val seekAllowed =
          wantSeek &&
            (overThresholdChecks >= 4 || kotlin.math.abs(driftMs) > 1_200L) &&
            nowMs - lastSeekAtMs >= 8_000L &&
            (driftMs > 0 || targetMs <= player.bufferedPosition - 2_000L)
        if (seekAllowed) {
          lastSeekAtMs = nowMs
          overThresholdChecks = 0
          player.setPlaybackSpeed(1.0f)
          player.seekTo(targetMs)
        } else {
          val speed = playbackSpeedForDrift(driftMs)
          if (kotlin.math.abs(player.playbackParameters.speed - speed) > 0.001f) {
            player.setPlaybackSpeed(speed)
          }
        }
      }
    }
  }
  return holder
}

/**
 * Vídeo no miniplayer/maximizado com Media3 ExoPlayer (padrão
 * Google/YouTube/Samsung; Meta/WhatsApp seguem o mesmo desenho):
 * poster integral primeiro até o 1º frame (depois sai da composição),
 * mudo sem track de áudio, erro cai no poster sem fechar o app.
 * A instância é do [SyncedPlayerHolder] (thumb = tela cheia).
 */
@Composable
internal fun SyncedMutedVideo(
  host: String,
  s: RemoteState,
  holder: SyncedPlayerHolder,
  modifier: Modifier = Modifier,
) {
  val v = s.overlay.video
  val item =
    remember(v.sessionId, v.sourceId, v.url, v.title, v.poster) { onAirMediaItem(s) }
  val player = holder.player
  Box(modifier.background(Color(0xFF0E1011)), contentAlignment = Alignment.Center) {
    if (holder.playable && player != null && !holder.failed) {
      AndroidView(
        factory = { ctx ->
          androidx.media3.ui.PlayerView(ctx).apply {
            this.player = player
            useController = false
            // Shutter opaco na cor do palco: sem flash transparente
            // entre poster e 1º frame (poster cobre até lá).
            setShutterBackgroundColor(android.graphics.Color.rgb(14, 16, 17))
          }
        },
        update = { if (it.player !== player) it.player = player },
        onRelease = { it.player = null },
        modifier = Modifier.fillMaxSize().testTag("miniplayer_video"),
      )
    }
    // Pôster POR CIMA até o 1º frame (bloco 23): alpha 0 sobre
    // SurfaceView às vezes nunca renderizava o frame.
    if (!holder.firstFrame || holder.failed || !holder.playable || player == null) {
      MediaPreviewImage(host, item)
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
