package com.example.ui.remote

import android.webkit.CookieManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.core.RemoteMediaItem
import com.example.core.RemoteState
import com.example.core.MEDIA_SEEK_DRIFT_MS
import com.example.core.mediaAnchorBaseMs
import com.example.core.mediaExtrapolates
import com.example.core.playbackSpeedForDrift
import com.example.network.TargetResolver
import com.example.ui.str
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
