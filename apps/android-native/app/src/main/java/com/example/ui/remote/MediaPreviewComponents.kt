package com.example.ui.remote

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.provider.Settings
import android.util.LruCache
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.RemoteMediaItem
import com.example.network.AndroidSessionCookieStore
import com.example.network.TargetResolver
import com.example.ui.theme.OnOverlayLight
import com.example.ui.theme.PanelRadius
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/**
 * Cache em memória (bounded LRU) para miniaturas/posters do controle remoto.
 * Evita baixar a mesma imagem repetidamente ao alternar abas ou rolar a grade.
 */
object MediaPreviewCache {
  private const val MAX_CACHE_KB = 8 * 1024 // 8 MB (celular simples)
  private const val MAX_POSTER_BYTES = 8 * 1024 * 1024

  private val cache =
    object : LruCache<String, Bitmap>(MAX_CACHE_KB) {
      override fun sizeOf(key: String, value: Bitmap): Int =
        (value.byteCount / 1024).coerceAtLeast(1)
    }

  // Dedupe: grade/miniplayer pedindo o mesmo pôster = 1 download.
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val inFlight = ConcurrentHashMap<String, Deferred<Bitmap?>>()

  fun get(key: String): Bitmap? = if (key.isBlank()) null else cache.get(key)

  fun put(key: String, bitmap: Bitmap) {
    if (key.isBlank()) return
    cache.put(key, bitmap)
  }

  fun clear() {
    cache.evictAll()
  }

  fun size(): Int = cache.size()

  /** Pressão de memória (MainActivity.onTrimMemory). */
  fun trim(level: Int) {
    when {
      // TRIM_MEMORY_UI_HIDDEN (20) em diante: app fora de tela.
      level >= 20 -> cache.evictAll()
      // TRIM_MEMORY_RUNNING_LOW (10)/CRITICAL (15): metade fora.
      level >= 10 -> cache.trimToSize(MAX_CACHE_KB / 2)
    }
  }

  /**
   * Carrega decodificando p/ o tamanho EXIBIDO (bucket), não sempre
   * 1920 px: thumb de grade/miniplayer a 1920 ocupava ~8 MB e o LRU
   * de 8 MB guardava UM pôster — rolar a grade rebaixava/redecodificava
   * sem parar (lag "do nada" em Mídias, bloco 19). Tela cheia pede o
   * bucket 1920, qualidade integral onde ela aparece.
   */
  suspend fun load(url: String, host: String, maxLongestPx: Int = 1920): Bitmap? {
    val key = if (maxLongestPx >= 1920) url else "$url#$maxLongestPx"
    get(key)?.let { return it }
    // Sem computeIfAbsent: download que falha na hora completava
    // dentro do compute e o invokeOnCompletion removia do mapa
    // ainda dentro dele (ConcurrentHashMap: Recursive update).
    val fresh =
      scope.async(start = kotlinx.coroutines.CoroutineStart.LAZY) {
        download(url, host, maxLongestPx)
      }
    val deferred = inFlight.putIfAbsent(key, fresh) ?: fresh
    if (deferred === fresh) {
      fresh.invokeOnCompletion { inFlight.remove(key, fresh) }
      fresh.start()
    } else {
      fresh.cancel()
    }
    return deferred.await()?.also { put(key, it) }
  }

  private fun download(url: String, host: String, maxLongestPx: Int): Bitmap? =
    runCatching {
      val conn = URL(url).openConnection() as HttpURLConnection
      conn.connectTimeout = 4000
      conn.readTimeout = 6000
      // Cookie da sessão só vai pro PC pareado, nunca p/ URL externa.
      if (conn.url.host == host) {
        AndroidSessionCookieStore().getCookieHeader(host)?.let {
          conn.setRequestProperty("Cookie", it)
        }
      }
      // Teto DURANTE a leitura (não depois de baixar tudo): pôster
      // gigante/HTML de erro não estoura a RAM do aparelho simples.
      val bytes =
        conn.inputStream.use { input ->
          val out = ByteArrayOutputStream()
          val buffer = ByteArray(16 * 1024)
          while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (out.size() + read > MAX_POSTER_BYTES) return@runCatching null
            out.write(buffer, 0, read)
          }
          out.toByteArray()
        }
      // Teto de decodificação: maior lado <= bucket exibido (tela
      // cheia 1920) via bounds + inSampleSize (pôster 8K de poucos
      // MB estourava a RAM ao decodificar integral).
      val capPx = maxLongestPx.coerceIn(1, 1920)
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
      var sample = 1
      while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) > capPx) {
        sample *= 2
      }
      val opts = BitmapFactory.Options().apply { inSampleSize = sample }
      val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
      // Amostra pode pousar logo acima do teto: escala final exata
      // p/ o bucket no maior lado, sem reter o maior.
      val longest = decoded?.let { maxOf(it.width, it.height) } ?: 0
      if (decoded != null && longest > capPx) {
        val ratio = capPx.toFloat() / longest
        val scaled = Bitmap.createScaledBitmap(
          decoded,
          (decoded.width * ratio).toInt().coerceAtLeast(1),
          (decoded.height * ratio).toInt().coerceAtLeast(1),
          true,
        )
        if (scaled !== decoded) decoded.recycle()
        scaled
      } else {
        decoded
      }
    }.getOrNull()
}

internal sealed interface PreviewImageState {
  data object Loading : PreviewImageState
  data class Success(val bitmap: Bitmap) : PreviewImageState
  data object PreviewPlaceholder : PreviewImageState
  data object Error : PreviewImageState
}

/** Respeita a preferência do sistema "Remover animações" (ANIMATOR_DURATION_SCALE == 0). */
@Composable
internal fun rememberReduceMotion(): Boolean {
  val context = LocalContext.current
  return remember(context) {
    runCatching {
      Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
      ) == 0f
    }.getOrDefault(false)
  }
}

/**
 * Bucket de decodificação do pôster p/ o maior lado exibido (px
 * físicos): sempre >= exibido (sem perda visível), degraus p/ reusar
 * cache entre thumb/preview. 0 = ainda não medido. Tela cheia = 1920.
 */
internal fun posterDecodeBucket(displayLongestPx: Int): Int =
  when {
    displayLongestPx <= 0 -> 0
    displayLongestPx <= 384 -> 384
    displayLongestPx <= 640 -> 640
    displayLongestPx <= 960 -> 960
    displayLongestPx <= 1280 -> 1280
    else -> 1920
  }

/** Skeleton com shimmer suave; cai para superfície estática se reduzir movimento estiver ativo. */
@Composable
internal fun ShimmerBox(
  modifier: Modifier = Modifier,
) {
  val reduceMotion = rememberReduceMotion()
  val base = MaterialTheme.colorScheme.surfaceVariant
  val highlight = MaterialTheme.colorScheme.surfaceContainerHighest
  if (reduceMotion) {
    Box(modifier.background(base))
  } else {
    val transition = rememberInfiniteTransition(label = "shimmer")
    // Sem `by`: o deslocamento é lido só na fase de desenho. Delegado,
    // cada shimmer (grade de pôsteres carregando = vários) recompunha
    // e realocava o Brush a cada frame, sem parar (bloco 19).
    val shiftState =
      transition.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec =
          infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
          ),
        label = "shimmerShift",
      )
    Box(
      modifier.drawBehind {
        val shift = shiftState.value
        drawRect(
          Brush.linearGradient(
            colors = listOf(base, highlight, base),
            start = Offset(shift, 0f),
            end = Offset(shift + 360f, 180f),
          )
        )
      }
    )
  }
}

/**
 * Poster/imagem do preview com cache em memória (LruCache), shimmer durante o
 * carregamento, fallback estilizado para prévia local (`preview://`) e estado de erro.
 */
@Composable
internal fun MediaPreviewImage(host: String, item: RemoteMediaItem) {
  val raw = if (item.isImage) item.playUrl.ifBlank { item.poster } else item.poster
  val isLocalPreview = raw.startsWith("preview://")
  val url =
    when {
      raw.isBlank() || isLocalPreview -> ""
      raw.startsWith("http://") || raw.startsWith("https://") -> raw
      raw.startsWith("/") -> "http://$host:${TargetResolver.SERVER_PORT}$raw"
      else -> "http://$host:${TargetResolver.SERVER_PORT}/$raw"
    }

  // Tamanho exibido medido (bucket): decodifica p/ ele, não 1920
  // sempre. Só escreve quando o bucket muda (resize animado não
  // recompõe por frame). Sem chave de URL: slot reusado c/ pôster
  // novo e mesmo tamanho não dispara onSizeChanged de novo.
  var decodeBucket by remember { mutableIntStateOf(0) }
  var loadedBucket by remember(url) {
    mutableIntStateOf(if (url.isNotBlank() && MediaPreviewCache.get(url) != null) 1920 else 0)
  }
  var state by remember(url, isLocalPreview) {
    mutableStateOf<PreviewImageState>(
      when {
        isLocalPreview -> PreviewImageState.PreviewPlaceholder
        url.isBlank() -> PreviewImageState.Error
        else -> MediaPreviewCache.get(url)?.let { PreviewImageState.Success(it) }
          ?: PreviewImageState.Loading
      }
    )
  }

  LaunchedEffect(url, isLocalPreview, decodeBucket) {
    if (isLocalPreview) {
      state = PreviewImageState.PreviewPlaceholder
      return@LaunchedEffect
    }
    if (url.isBlank() || (!url.startsWith("http://") && !url.startsWith("https://"))) {
      state = PreviewImageState.Error
      return@LaunchedEffect
    }
    // Já tem bitmap >= exibido (encolheu/rotação): mantém, sem baixar.
    if (state is PreviewImageState.Success && decodeBucket in 1..loadedBucket) {
      return@LaunchedEffect
    }
    MediaPreviewCache.get(url)?.let { cached ->
      loadedBucket = 1920
      state = PreviewImageState.Success(cached)
      return@LaunchedEffect
    }
    if (decodeBucket <= 0) return@LaunchedEffect // espera a 1ª medição
    // Cresceu (ex.: preview -> maior): mantém o bitmap atual na tela
    // enquanto o maior carrega, sem piscar shimmer.
    if (state !is PreviewImageState.Success) state = PreviewImageState.Loading
    val decoded = MediaPreviewCache.load(url, host, decodeBucket)
    if (decoded != null) {
      loadedBucket = decodeBucket
      state = PreviewImageState.Success(decoded)
    } else if (state !is PreviewImageState.Success) {
      state = PreviewImageState.Error
    }
  }

  Box(
    Modifier.fillMaxSize().onSizeChanged {
      val bucket = posterDecodeBucket(maxOf(it.width, it.height))
      if (bucket > 0 && bucket != decodeBucket) decodeBucket = bucket
    }
  ) {
  when (val current = state) {
    is PreviewImageState.Success -> {
      Image(
        bitmap = current.bitmap.asImageBitmap(),
        contentDescription = item.title,
        modifier = Modifier.fillMaxSize(),
        contentScale = ContentScale.Fit,
      )
    }
    PreviewImageState.Loading -> {
      Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        ShimmerBox(Modifier.fillMaxSize())
        Icon(
          if (item.isImage) Icons.Rounded.Image else Icons.Rounded.PlayArrow,
          contentDescription = item.title,
          tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
          modifier = Modifier.size(32.dp),
        )
      }
    }
    PreviewImageState.PreviewPlaceholder -> {
      Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(6.dp),
          modifier = Modifier.padding(8.dp),
        ) {
          Icon(
            if (item.isImage) Icons.Rounded.Image else Icons.Rounded.PlayArrow,
            contentDescription = item.title,
            tint = OnOverlayLight.copy(alpha = 0.9f),
            modifier = Modifier.size(34.dp),
          )
          Surface(
            shape = RoundedCornerShape(PanelRadius.pill),
            color = OnOverlayLight.copy(alpha = 0.16f),
          ) {
            Text(
              stringResource(R.string.media_preview_badge),
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
              color = OnOverlayLight,
              fontSize = 10.sp,
              fontWeight = FontWeight.SemiBold,
            )
          }
        }
      }
    }
    PreviewImageState.Error -> {
      Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(4.dp),
          modifier = Modifier.padding(8.dp),
        ) {
          Icon(
            Icons.Rounded.BrokenImage,
            contentDescription = stringResource(R.string.media_preview_error),
            tint = OnOverlayLight.copy(alpha = 0.72f),
            modifier = Modifier.size(28.dp),
          )
          Text(
            stringResource(R.string.media_preview_error),
            color = OnOverlayLight.copy(alpha = 0.78f),
            fontSize = 10.sp,
          )
        }
      }
    }
  }
  }
}
