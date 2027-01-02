package com.example.ui.remote

import android.content.Context
import androidx.compose.ui.graphics.Color
import com.example.R
import com.example.core.RemoteState
import com.example.ui.str
import com.example.ui.theme.MeetingPanelColors
import kotlin.math.abs
import org.json.JSONObject

/**
 * Helpers puros do remote (rótulos, cores, resumo no ar e corpo de cena),
 * extraídos de RemoteHelpers.kt sem mudança de comportamento — mesmo
 * pacote, mesmos nomes/assinaturas; nenhum chamador muda.
 */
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
