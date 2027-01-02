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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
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

  private fun keyFor(url: String, maxLongestPx: Int): String =
    if (maxLongestPx >= 1920) url else "$url#$maxLongestPx"

  private val buckets = listOf(384, 448, 512, 640, 768, 960, 1280, 1920)

  /**
   * Menor bucket em cache que cobre o pedido (>= exibido), ou o
   * integral: leitura síncrona p/ a 1ª composição do item reciclado
   * já nascer com o pôster, sem frame de shimmer. Bucket 0 (ainda
   * não medido) devolve o integral se houver — sem flash de
   * shimmer esperando a 1ª medição (crítico bloco 27).
   */
  fun getWithBucket(url: String, maxLongestPx: Int): Pair<Bitmap, Int>? {
    if (url.isBlank()) return null
    if (maxLongestPx <= 0) return get(url)?.let { it to 1920 }
    for (bucket in buckets) {
      if (bucket < maxLongestPx) continue
      cache.get(keyFor(url, bucket))?.let { return it to bucket }
    }
    return null
  }

  fun get(url: String, maxLongestPx: Int): Bitmap? =
    getWithBucket(url, maxLongestPx)?.first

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
    val key = keyFor(url, maxLongestPx)
    get(url, maxLongestPx)?.let { return it }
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
          val out = ByteArrayOutputStream(
            // Presize com teto: contentLength gigante não pré-aloca MBs.
            conn.contentLengthLong.coerceIn(16 * 1024L, 256 * 1024L).toInt()
          )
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
    displayLongestPx <= 448 -> 448
    displayLongestPx <= 512 -> 512
    displayLongestPx <= 640 -> 640
    displayLongestPx <= 768 -> 768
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
      modifier.drawWithCache {
        val brush =
          Brush.linearGradient(
            colors = listOf(base, highlight, base),
            start = Offset(0f, 0f),
            end = Offset(360f, 180f),
          )
        onDrawBehind {
          // Retângulo EXPANDIDO: traduzir o rect do tamanho exato
          // deixava faixa descoberta (transparente) no lado oposto
          // ao deslocamento. Expandido cobre a caixa em todo o
          // curso (-300..900); fora do gradiente vale a cor base.
          withTransform({ translate(shiftState.value, 0f) }) {
            drawRect(
              brush = brush,
              topLeft = Offset(-900f, 0f),
              size = Size(size.width + 1800f, size.height),
            )
          }
        }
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
  MediaPreviewImage(
    host = host,
    raw = if (item.isImage) item.playUrl.ifBlank { item.poster } else item.poster,
    isImage = item.isImage,
    title = item.title,
  )
}

/**
 * Variante com parâmetros primitivos p/ itens de lista: RemoteMediaItem
 * carrega JSONObject (instável), então a versão com item recompunha a
 * cada tick de telemetria mesmo sem o pôster mudar; com String/Boolean
 * o Compose pula o pôster inteiro no scroll/tick.
 */
@Composable
internal fun MediaPreviewImage(
  host: String,
  raw: String,
  isImage: Boolean,
  title: String,
  contentScale: ContentScale = ContentScale.Fit,
) {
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
    mutableIntStateOf(MediaPreviewCache.getWithBucket(url, decodeBucket)?.second ?: 0)
  }
  var state by remember(url, isLocalPreview) {
    mutableStateOf<PreviewImageState>(
      when {
        isLocalPreview -> PreviewImageState.PreviewPlaceholder
        url.isBlank() -> PreviewImageState.Error
        else -> MediaPreviewCache.get(url, decodeBucket)?.let { PreviewImageState.Success(it) }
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
    // Antes de esperar medição: integral/maior em cache entra já
    // (bucket 0 inclusive), sem flash de shimmer.
    MediaPreviewCache.getWithBucket(url, decodeBucket)?.let { (cached, bucket) ->
      loadedBucket = bucket
      if ((state as? PreviewImageState.Success)?.bitmap !== cached) {
        state = PreviewImageState.Success(cached)
      }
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
        bitmap = remember(current.bitmap) { current.bitmap.asImageBitmap() },
        contentDescription = title,
        modifier = Modifier.fillMaxSize(),
        contentScale = contentScale,
      )
    }
    PreviewImageState.Loading -> {
      Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        ShimmerBox(Modifier.fillMaxSize())
        Icon(
          if (isImage) Icons.Rounded.Image else Icons.Rounded.PlayArrow,
          contentDescription = title,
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
            if (isImage) Icons.Rounded.Image else Icons.Rounded.PlayArrow,
            contentDescription = title,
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
