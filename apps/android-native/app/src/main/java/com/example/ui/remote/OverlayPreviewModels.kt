package com.example.ui.remote

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.RemoteMeeting
import com.example.core.RemotePart
import com.example.core.RemoteSpeaker
import com.example.core.RemoteState
import com.example.core.obj
import com.example.core.objects
import com.example.core.str
import com.example.ui.str

/**
 * Chave única para ativar/desativar o módulo de prévia 16:9 APROXIMADA
 * do `/overlay` (bloco 41: não é o overlay real do OBS, é uma
 * reconstrução em Compose a partir do estado; pode diferir).
 */
internal const val MINI_OVERLAY_PREVIEW_ENABLED = true

internal enum class MiniOverlayPreviewKind {
  HIDDEN,
  COVER,
  YEARTEXT,
  PART,
  VIDEO,
  IMAGE,
  TIMER,
  SPEAKER,
  QR,
  RESOURCE,
}

internal data class MiniOverlayPreviewModel(
  val kind: MiniOverlayPreviewKind,
  val eyebrow: String,
  val headline: String,
  val subline: String = "",
  val badge: String = "",
  val sectionKey: String = "",
  val isLive: Boolean = false,
  // Lower thirds ativos são camada INDEPENDENTE sobre a cena no
  // overlay real (speakerScene): viajam sempre, mesmo com parte/
  // vídeo/capa no ar (bloco 41, crítico: LT sumia sobre a cena).
  val speakers: List<OverlaySpeakerSlot> = emptyList(),
  // Variante da capa resolvida como no overlay.js: "cover",
  // "yeartext" ou "cover-yeartext" (alterna a cada delay).
  val coverVariant: String = "",
  val coverDelaySeconds: Int = 10,
)

internal data class OverlayPalette(
  val monthTitle: Color,
  val monthLine: Color,
  val monthAccent: Color,
  val monthMeta: Color,
  val ruleColor: Color,
)

internal data class YearTextParts(
  val quote: String,
  val reference: String,
)

internal data class OverlayPartViewData(
  val part: RemotePart?,
  val iconKey: String,
  val sectionColor: Color,
  val sectionLabel: String,
  val title: String,
  val showTitle: Boolean,
  val studyBook: String,
  val studyContext: String,
  val studyTitle: String,
  val showStudyDetails: Boolean,
  val durationText: String,
  val showDuration: Boolean,
  val detailText: String,
  val showDetail: Boolean,
  val imagePath: String,
  val showPartImage: Boolean,
  val isSvgImage: Boolean,
  val showPartQr: Boolean,
  val qrUrl: String,
  val qrTitle: String,
  val qrCaption: String,
)

internal data class OverlaySpeakerSlot(
  val index: Int,
  val name: String,
  val description: String,
  val position: String,
)

internal val OverlayPaperBg = Color(0xFFFFFFFF)
internal val OverlayInk = Color(0xFF292929)
internal val OverlayInkSoft = Color(0xFF5E5A55)
internal val OverlaySubtleGray = Color(0xFF737373)
internal val OverlayStageBg = Color(0xFF16191A)
internal val OverlayPartImageBg = Color(0xFFF3F0EB)
internal val OverlayCardBorder = Color(0x24292929)
internal val OverlaySpeakerBorder = Color(0x29292929)

private val DefaultMonthTitle = Color(0xFF4F2B0F)
private val DefaultMonthLine = Color(0xFF577375)
private val DefaultMonthMeta = Color(0xFF686868)
private val DefaultRuleGold = Color(0xFFAB7800)
private val OverlayTreasures = Color(0xFF2A6B77)
private val OverlayMinistry = Color(0xFFAB7800)
private val OverlayLife = Color(0xFF942924)

private val WatchtowerIconRegex = Regex("sentinela|watchtower", RegexOption.IGNORE_CASE)
private val YearTextSplitRegex = Regex("^(.*?)\\s*[—–-]\\s*([^\\s—–-][^—–-]{1,40})$")
private val DigitsRegex = Regex("\\d")

internal fun resolveOverlayPalette(state: RemoteState): OverlayPalette {
  val th = state.meeting?.theme
  val monthTitle = hexColor(th?.title.orEmpty(), DefaultMonthTitle)
  val monthLine = hexColor(th?.line.orEmpty(), DefaultMonthLine)
  val monthAccent = hexColor(th?.accent.orEmpty(), monthLine)
  val monthMeta = hexColor(th?.meta.orEmpty(), DefaultMonthMeta)
  val lineParsed = runCatching { Color(android.graphics.Color.parseColor(th?.line?.trim().orEmpty())) }.getOrNull()
  val ruleColor =
    if (lineParsed != null) {
      val maxCh = maxOf(lineParsed.red, lineParsed.green, lineParsed.blue)
      val minCh = minOf(lineParsed.red, lineParsed.green, lineParsed.blue)
      val sat = if (maxCh > 0f) (maxCh - minCh) / maxCh else 0f
      if (sat >= 0.18f) monthLine else DefaultRuleGold
    } else {
      DefaultRuleGold
    }
  return OverlayPalette(
    monthTitle = monthTitle,
    monthLine = monthLine,
    monthAccent = monthAccent,
    monthMeta = monthMeta,
    ruleColor = ruleColor,
  )
}

internal fun overlaySectionColor(sectionKey: String): Color =
  when (sectionKey.trim().lowercase()) {
    "ministry" -> OverlayMinistry
    "life" -> OverlayLife
    else -> OverlayTreasures
  }

internal fun resolveSectionIconKey(
  sectionKey: String,
  part: RemotePart?,
  meeting: RemoteMeeting?,
): String {
  val isWatchtowerStudy =
    meeting?.type == "weekend" &&
      (part?.id?.endsWith("-study") == true ||
        WatchtowerIconRegex.containsMatchIn("${part?.section.orEmpty()} ${part?.title.orEmpty()}"))
  if (isWatchtowerStudy) return "watchtower"
  val normalized = sectionKey.trim().lowercase()
  return if (normalized in setOf("treasures", "ministry", "life", "neutral")) normalized else "neutral"
}

internal fun overlayUserTypeScale(state: RemoteState): Float =
  when (state.settings.raw.str("overlayScale", "normal")) {
    "xsmall" -> 0.84f
    "small" -> 1.00f
    "large" -> 1.32f
    "xlarge" -> 1.48f
    else -> 1.15f
  }

internal fun overlayCoverTypeScale(state: RemoteState): Float =
  when (state.settings.raw.str("overlayScale", "normal")) {
    "xsmall" -> 0.70f
    "small" -> 0.82f
    "large" -> 1.08f
    "xlarge" -> 1.22f
    else -> 0.94f
  }

internal fun splitYearText(text: String): YearTextParts {
  val clean = text.trim()
  val match = YearTextSplitRegex.matchEntire(clean)
  if (match != null) {
    val quote = match.groupValues[1].trim()
    val ref = match.groupValues[2].trim()
    if (quote.length > 12 && DigitsRegex.containsMatchIn(ref)) {
      return YearTextParts(quote = quote, reference = ref)
    }
  }
  return YearTextParts(quote = clean, reference = "")
}

internal fun resolveCoverArtCandidates(meeting: RemoteMeeting?): List<String> {
  if (meeting == null) return emptyList()
  val pub = meeting.raw.obj("publication")
  val wt = meeting.raw.obj("watchtower")
  val rawList = buildList {
    add(pub.str("coverPath"))
    add(wt.str("imagePath"))
    wt.objects("images").forEach { add(it.str("path")) }
  }
  return rawList.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
}

internal fun resolvePartViewData(state: RemoteState): OverlayPartViewData {
  val meeting = state.meeting
  val ov = state.overlay
  val settings = state.settings
  val activeId = ov.activePartId.ifBlank { ov.selectedPartId }
  val part =
    meeting?.program?.firstOrNull { it.id == activeId } ?: meeting?.program?.firstOrNull()
  val section = part?.sectionKey?.ifBlank { "neutral" } ?: "neutral"
  val iconKey = resolveSectionIconKey(section, part, meeting)
  val secColor = overlaySectionColor(section)
  val display = part?.display
  val hasStudy = part?.hasStudyContent == true
  val showStudyDetails =
    part != null &&
      display?.study != false &&
      hasStudy &&
      part.id in settings.partStudyDetailsIds
  val rawImage = part?.let { it.study.imagePath.ifBlank { it.imagePath }.trim() }.orEmpty()
  val showPartImage =
    part != null &&
      display?.image != false &&
      rawImage.isNotEmpty() &&
      part.id !in settings.partImageHiddenIds
  val showPartQr =
    part != null &&
      settings.qrInPartEnabled &&
      part.id in settings.partQrIds &&
      ov.resource.url.isNotBlank()
  val cleanedDuration =
    part?.durationLabel?.trim()?.trimStart('(')?.trimEnd(')')?.trim().orEmpty()
  val studyContext =
    if (part != null) {
      listOf(part.study.chapter.trim(), part.study.subject.trim())
        .filter { it.isNotEmpty() }
        .distinct()
        .joinToString(" ")
    } else {
      ""
    }
  return OverlayPartViewData(
    part = part,
    iconKey = iconKey,
    sectionColor = secColor,
    sectionLabel = part?.section.orEmpty(),
    title = part?.title.orEmpty(),
    showTitle = display?.title != false,
    studyBook = part?.study?.book.orEmpty(),
    studyContext = studyContext,
    studyTitle = part?.study?.title.orEmpty(),
    showStudyDetails = showStudyDetails,
    durationText = cleanedDuration,
    showDuration = display?.duration != false && cleanedDuration.isNotEmpty(),
    detailText = part?.detail.orEmpty(),
    showDetail = display?.detail != false && !part?.detail.isNullOrBlank(),
    imagePath = rawImage,
    showPartImage = showPartImage,
    isSvgImage = rawImage.substringBefore('?').endsWith(".svg", ignoreCase = true),
    showPartQr = showPartQr,
    qrUrl = ov.resource.url.trim(),
    qrTitle = ov.resource.title,
    qrCaption = ov.resource.caption,
  )
}

internal fun resolveActiveSpeakers(state: RemoteState): List<OverlaySpeakerSlot> {
  val ov = state.overlay
  val positions = state.settings.speakerPositions
  return ov.activeSpeakerIndices
    .distinct()
    .take(4)
    .mapNotNull { idx ->
      val sp: RemoteSpeaker = ov.speakers.getOrNull(idx) ?: return@mapNotNull null
      val name = sp.name.trim()
      val desc = if (sp.showDescription) sp.description.trim() else ""
      if (name.isEmpty() && desc.isEmpty()) return@mapNotNull null
      val pos = positions.getOrNull(idx)?.takeIf { it in setOf("left", "center", "right") } ?: "center"
      OverlaySpeakerSlot(index = idx, name = name, description = desc, position = pos)
    }
}

internal fun formatOverlayClockValue(seconds: Int): String {
  val safe = seconds.coerceAtLeast(0)
  val hours = safe / 3600
  val minutes = (safe % 3600) / 60
  val rem = safe % 60
  return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, rem)
  else "%d:%02d".format(minutes, rem)
}

/**
 * Variante da capa como no overlay.js (`coverVariant`): desligado nas
 * configurações = só capa; senão o transitório do acionamento rápido
 * vence o padrão configurado; valor desconhecido cai no loop.
 */
internal fun resolveCoverVariant(state: RemoteState): String {
  if (!state.settings.coverYearTextEnabled) return "cover"
  val raw =
    state.overlay.coverDisplay.ifBlank { state.settings.coverDisplayMode }
      .ifBlank { "cover-yeartext" }
  return if (raw in setOf("cover-yeartext", "cover", "yeartext")) raw else "cover-yeartext"
}

/** Fase do loop capa↔texto do ano: capa primeiro, alterna a cada delay. */
internal fun coverLoopShowsYearText(elapsedSeconds: Long, delaySeconds: Int): Boolean {
  val delay = delaySeconds.coerceIn(3, 120).toLong()
  if (elapsedSeconds < delay) return false
  return (elapsedSeconds / delay) % 2L == 1L
}

internal fun resolveMiniOverlayPreview(
  state: RemoteState,
  yearText: String = "",
): MiniOverlayPreviewModel {
  val ov = state.overlay
  val meeting = state.meeting
  val speakers = resolveActiveSpeakers(state)
  val variant = resolveCoverVariant(state)
  val delay = state.settings.coverYearTextDelaySeconds.coerceIn(3, 120)
  // Texto do ano honesto: manual vence o buscado; sem texto, headline
  // vazia (a cena mostra placeholder) — nunca a leitura bíblica
  // disfarçada de citação (bloco 41, crítico de design).
  val resolvedYearText =
    state.settings.raw.str("coverYearTextManual").trim().ifBlank { yearText.trim() }

  val base =
    when {
      !ov.visible && speakers.isNotEmpty() ->
        MiniOverlayPreviewModel(
          kind = MiniOverlayPreviewKind.SPEAKER,
          eyebrow = "",
          headline = speakers.joinToString(" · ") { it.name },
          subline = speakers.firstOrNull { it.description.isNotBlank() }?.description.orEmpty(),
          isLive = true,
        )

      !ov.visible ->
        MiniOverlayPreviewModel(
          kind = MiniOverlayPreviewKind.HIDDEN,
          eyebrow = "",
          headline = "",
          isLive = false,
        )

      mediaOnAir(state) && (ov.mode == "image" || ov.video.mediaType == "image") ->
        MiniOverlayPreviewModel(
          kind = MiniOverlayPreviewKind.IMAGE,
          eyebrow = "",
          headline = ov.video.title.trim(),
          badge = ov.video.partId,
          isLive = true,
        )

      mediaOnAir(state) ->
        MiniOverlayPreviewModel(
          kind = MiniOverlayPreviewKind.VIDEO,
          eyebrow = "",
          headline = ov.video.title.trim(),
          subline = ov.video.description.trim(),
          isLive = true,
        )

      // Texto do ano só quando a variante é yeartext E há texto; sem
      // texto o overlay real fica na capa (coverSequenceMode).
      ov.mode == "cover" && variant == "yeartext" && resolvedYearText.isNotBlank() ->
        MiniOverlayPreviewModel(
          kind = MiniOverlayPreviewKind.YEARTEXT,
          eyebrow = meeting?.publicationLabel?.ifBlank { meeting.dateRange }.orEmpty(),
          headline = resolvedYearText,
          subline = meeting?.publicationTitle.orEmpty(),
          isLive = true,
        )

      ov.mode == "cover" ->
        MiniOverlayPreviewModel(
          kind = MiniOverlayPreviewKind.COVER,
          eyebrow = meeting?.dateRange.orEmpty(),
          headline = meeting?.publicationLabel?.ifBlank { meeting.publicationTitle }.orEmpty(),
          subline = meeting?.bibleReading.orEmpty(),
          isLive = true,
        )

      ov.mode == "part" -> {
        val activeId = ov.activePartId.ifBlank { ov.selectedPartId }
        val part =
          meeting?.program?.firstOrNull { it.id == activeId } ?: meeting?.program?.firstOrNull()
        MiniOverlayPreviewModel(
          kind = MiniOverlayPreviewKind.PART,
          eyebrow = part?.section.orEmpty(),
          headline = part?.title.orEmpty(),
          subline = part?.detail.orEmpty(),
          badge = part?.durationLabel.orEmpty(),
          sectionKey = part?.sectionKey.orEmpty(),
          isLive = true,
        )
      }

      ov.mode == "timer" -> {
        val activeId = ov.activePartId.ifBlank { ov.selectedPartId }
        val activePartTitle =
          meeting?.program?.firstOrNull { it.id == activeId }?.title.orEmpty()
        MiniOverlayPreviewModel(
          kind = MiniOverlayPreviewKind.TIMER,
          eyebrow = activePartTitle,
          headline = "",
          isLive = true,
        )
      }

      ov.mode == "speaker" ->
        MiniOverlayPreviewModel(
          kind = MiniOverlayPreviewKind.SPEAKER,
          eyebrow = "",
          headline = speakers.joinToString(" · ") { it.name },
          subline = speakers.firstOrNull { it.description.isNotBlank() }?.description.orEmpty(),
          isLive = true,
        )

      ov.mode == "qr" -> {
        val resTitle = ov.resource.title.ifBlank { ov.resourceTitle }
        MiniOverlayPreviewModel(
          kind = MiniOverlayPreviewKind.QR,
          eyebrow = ov.resource.label,
          headline = resTitle,
          subline = ov.resource.subtitle.ifBlank { ov.resource.caption },
          isLive = true,
        )
      }

      else -> {
        val resTitle = ov.resource.title.ifBlank { ov.resourceTitle }
        MiniOverlayPreviewModel(
          kind = MiniOverlayPreviewKind.RESOURCE,
          eyebrow = ov.resource.label,
          headline = resTitle,
          subline = ov.resource.subtitle.ifBlank { ov.resource.caption },
          isLive = true,
        )
      }
    }
  return base.copy(
    speakers = speakers,
    coverVariant = if (ov.mode == "cover") variant else "",
    coverDelaySeconds = delay,
    // LT no ar conta como ao vivo mesmo com cena oculta.
    isLive = base.isLive || speakers.isNotEmpty(),
  )
}

@Composable
internal fun overlayModeLabel(kind: MiniOverlayPreviewKind): String {
  val context = LocalContext.current
  return when (kind) {
    MiniOverlayPreviewKind.HIDDEN -> context.str(R.string.mini_preview_hidden)
    MiniOverlayPreviewKind.COVER -> context.str(R.string.mini_preview_cover)
    MiniOverlayPreviewKind.YEARTEXT -> context.str(R.string.mini_preview_yeartext)
    MiniOverlayPreviewKind.PART -> context.str(R.string.mini_preview_part)
    MiniOverlayPreviewKind.VIDEO, MiniOverlayPreviewKind.IMAGE ->
      context.str(R.string.phase_media)
    MiniOverlayPreviewKind.TIMER -> context.str(R.string.home_timer)
    MiniOverlayPreviewKind.SPEAKER -> context.str(R.string.lt_single_on_air)
    MiniOverlayPreviewKind.QR -> context.str(R.string.mini_preview_qr)
    MiniOverlayPreviewKind.RESOURCE -> context.str(R.string.mini_preview_resource)
  }
}

/** Escala proporcional ao canvas 1920x1080 do OBS `/overlay`. */
internal fun Float.pxDp(scale: Float, minDp: Dp = 0.5.dp): Dp =
  (this * scale).dp.coerceAtLeast(minDp)

internal fun Float.pxSp(scale: Float, minSp: Float = 4f): TextUnit =
  (this * scale).coerceAtLeast(minSp).sp
