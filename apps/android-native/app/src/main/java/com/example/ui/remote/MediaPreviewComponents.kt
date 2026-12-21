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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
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
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Cache em memória (bounded LRU) para miniaturas/posters do controle remoto.
 * Evita baixar a mesma imagem repetidamente ao alternar abas ou rolar a grade.
 */
object MediaPreviewCache {
  private const val MAX_CACHE_KB = 12 * 1024 // 12 MB

  private val cache =
    object : LruCache<String, Bitmap>(MAX_CACHE_KB) {
      override fun sizeOf(key: String, value: Bitmap): Int =
        (value.byteCount / 1024).coerceAtLeast(1)
    }

  fun get(key: String): Bitmap? = if (key.isBlank()) null else cache.get(key)

  fun put(key: String, bitmap: Bitmap) {
    if (key.isBlank()) return
    cache.put(key, bitmap)
  }

  fun clear() {
    cache.evictAll()
  }

  fun size(): Int = cache.size()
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
    val shift by transition.animateFloat(
      initialValue = -300f,
      targetValue = 900f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 1250, easing = LinearEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "shimmerShift",
    )
    val brush =
      Brush.linearGradient(
        colors = listOf(base, highlight, base),
        start = Offset(shift, 0f),
        end = Offset(shift + 360f, 180f),
      )
    Box(modifier.background(brush))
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

  LaunchedEffect(url, isLocalPreview) {
    if (isLocalPreview) {
      state = PreviewImageState.PreviewPlaceholder
      return@LaunchedEffect
    }
    if (url.isBlank() || (!url.startsWith("http://") && !url.startsWith("https://"))) {
      state = PreviewImageState.Error
      return@LaunchedEffect
    }
    MediaPreviewCache.get(url)?.let { cached ->
      state = PreviewImageState.Success(cached)
      return@LaunchedEffect
    }
    state = PreviewImageState.Loading
    val decoded =
      withContext(Dispatchers.IO) {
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
          val bytes = conn.inputStream.use { it.readBytes() }
          if (bytes.size > 8 * 1024 * 1024) return@runCatching null
          val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
          BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
          var sample = 1
          while (bounds.outWidth / sample > 1280 || bounds.outHeight / sample > 720) sample *= 2
          BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
          )
        }.getOrNull()
      }
    state =
      if (decoded != null) {
        MediaPreviewCache.put(url, decoded)
        PreviewImageState.Success(decoded)
      } else {
        PreviewImageState.Error
      }
  }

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
