package com.example.ui.remote

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.RemoteState
import com.example.core.createQrBitmap
import com.example.core.stopwatchSeconds
import com.example.core.timerModeCapabilities
import com.example.core.timerOvertimeSeconds
import com.example.core.timerRemainingSeconds
import com.example.ui.str
import java.util.Calendar

@Composable
internal fun MiniTimerOverlayScene(
  state: RemoteState,
  clock: LiveClock,
  palette: OverlayPalette,
  canvasScale: Float,
  userTypeScale: Float,
  compactThumb: Boolean,
) {
  val context = LocalContext.current
  val t = state.timer
  val caps = remember(t.displayMode) { timerModeCapabilities(t.displayMode) }
  val elapsedMs = clock.timerElapsedMs(t)
  val elapsedSec = clock.timerExtraSeconds(t)
  val overtime =
    if (caps.isClock || caps.isStopwatch) 0
    else timerOvertimeSeconds(t, elapsedSec)
  val readout =
    when {
      caps.isClock -> {
        val now = Calendar.getInstance()
        "%02d:%02d:%02d".format(
          now.get(Calendar.HOUR_OF_DAY),
          now.get(Calendar.MINUTE),
          now.get(Calendar.SECOND),
        )
      }
      caps.isStopwatch -> formatOverlayClockValue(stopwatchSeconds(elapsedMs))
      overtime > 0 -> "+${formatOverlayClockValue(overtime)}"
      else -> {
        val rem =
          if (t.durationSeconds > 0) timerRemainingSeconds(t.durationSeconds, elapsedMs)
          else t.remainingSeconds
        formatOverlayClockValue(rem.coerceAtLeast(0))
      }
    }
  val eyebrowLabel =
    when {
      caps.isClock -> context.str(R.string.timer_eyebrow_clock)
      caps.isStopwatch -> context.str(R.string.timer_eyebrow_stopwatch)
      else -> context.str(R.string.timer_eyebrow_timer)
    }
  val captionLabel =
    when {
      caps.isClock -> context.str(R.string.overlay_local_time)
      state.meeting?.isWeekend == true -> context.str(R.string.overlay_weekend_meeting)
      else -> context.str(R.string.overlay_midweek_meeting)
    }

  Box(Modifier.fillMaxSize().background(OverlayPaperBg)) {
    val stripeHeight = if (compactThumb) 2.dp else 18f.pxDp(canvasScale, 2.dp)
    Box(Modifier.fillMaxWidth().height(stripeHeight).background(palette.monthLine))

    Column(
      Modifier
        .fillMaxSize()
        .padding(horizontal = if (compactThumb) 6.dp else 120f.pxDp(canvasScale, 12.dp)),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      if (!compactThumb) {
        Text(
          text = eyebrowLabel.uppercase(),
          color = palette.monthLine,
          fontSize = (46f * userTypeScale).pxSp(canvasScale, 8f),
          fontWeight = FontWeight.ExtraBold,
          letterSpacing = (8.2f * userTypeScale).pxSp(canvasScale, 0.9f),
          maxLines = 1,
        )
        Spacer(Modifier.height(28f.pxDp(canvasScale, 4.dp)))
        Box(
          Modifier
            .width(240f.pxDp(canvasScale, 28.dp))
            .height(5f.pxDp(canvasScale, 1.5.dp))
            .background(palette.ruleColor)
        )
        Spacer(Modifier.height(34f.pxDp(canvasScale, 5.dp)))
      }
      Text(
        text = readout,
        color = palette.monthTitle,
        fontSize = if (compactThumb) 13.5.sp else (280f * userTypeScale).pxSp(canvasScale, 28f),
        lineHeight = if (compactThumb) 15.sp else (260f * userTypeScale).pxSp(canvasScale, 28f),
        fontWeight = FontWeight.Bold,
        style =
          MaterialTheme.typography.displayLarge.copy(
            fontSize = if (compactThumb) 13.5.sp else (280f * userTypeScale).pxSp(canvasScale, 28f),
            lineHeight = if (compactThumb) 15.sp else (260f * userTypeScale).pxSp(canvasScale, 28f),
            fontFeatureSettings = "tnum",
          ),
        maxLines = 1,
      )
      if (!compactThumb) {
        Spacer(Modifier.height(36f.pxDp(canvasScale, 5.dp)))
        Text(
          text = captionLabel.uppercase(),
          color = OverlaySubtleGray,
          fontSize = (36f * userTypeScale).pxSp(canvasScale, 7f),
          fontWeight = FontWeight.Bold,
          letterSpacing = (4.3f * userTypeScale).pxSp(canvasScale, 0.5f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
internal fun MiniSpeakerOverlayStage(
  state: RemoteState,
  palette: OverlayPalette,
  canvasScale: Float,
  userTypeScale: Float,
  compactThumb: Boolean,
  // Sobre outra cena (parte/vídeo/capa): sem fundo próprio, só os
  // cartões — no overlay real a speakerScene é camada transparente.
  overScene: Boolean = false,
) {
  val slots = remember(state.overlay, state.settings.speakerPositions) { resolveActiveSpeakers(state) }
  val gridWidth = state.settings.lowerThirdTwoLayout == "grid"
  val isManual = state.settings.lowerThirdLayout == "manual"
  val growLongName = state.settings.lowerThirdLongName == "grow"
  val count = slots.size.coerceAtLeast(1)

  val hPad = if (compactThumb) 4.dp else 77f.pxDp(canvasScale, 10.dp)
  val bPad = if (compactThumb) 4.dp else 65f.pxDp(canvasScale, 10.dp)

  Box(
    Modifier
      .fillMaxSize()
      .then(if (overScene) Modifier else Modifier.background(OverlayStageBg))
      .padding(start = hPad, end = hPad, bottom = bPad),
    contentAlignment = Alignment.BottomStart,
  ) {
    if (compactThumb) {
      val names = slots.joinToString(" · ") { it.name }.ifBlank { "—" }
      SpeakerLowerThirdCard(
        name = names,
        description = "",
        palette = palette,
        nameSize = 7.sp,
        descSize = 5.sp,
        barWidth = 2.5.dp,
        ruleWidth = 18.dp,
        ruleHeight = 1.dp,
        cornerRadius = 2.dp,
        padH = 5.dp,
        padV = 3.dp,
        fillWidth = true,
      )
    } else {
      val nameBasePx =
        when {
          growLongName -> 48f
          count == 1 -> 70f
          count == 2 -> 60f
          else -> 52f
        }
      val descBasePx =
        when {
          count == 1 -> 34f
          count == 2 -> 30f
          else -> 27f
        }
      val nameSize = (nameBasePx * userTypeScale).pxSp(canvasScale, 9f)
      val descSize = (descBasePx * userTypeScale).pxSp(canvasScale, 7f)
      val barWidth = 12f.pxDp(canvasScale, 3.dp)
      val ruleWidth = 130f.pxDp(canvasScale, 20.dp)
      val ruleHeight = 3f.pxDp(canvasScale, 1.5.dp)
      val corner = 12f.pxDp(canvasScale, 3.dp)
      val cardPadH = 26f.pxDp(canvasScale, 6.dp)
      val cardPadV = 18f.pxDp(canvasScale, 4.dp)
      val stackGap = 14f.pxDp(canvasScale, 4.dp)

      if (isManual) {
        val left = slots.filter { it.position == "left" }
        val center = slots.filter { it.position == "center" }
        val right = slots.filter { it.position == "right" }
        Row(
          Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(stackGap),
          verticalAlignment = Alignment.Bottom,
        ) {
          listOf(left, center, right).forEach { laneSlots ->
            Column(
              Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(stackGap, Alignment.Bottom),
            ) {
              laneSlots.forEach { slot ->
                SpeakerLowerThirdCard(
                  name = slot.name,
                  description = slot.description,
                  palette = palette,
                  nameSize = nameSize,
                  descSize = descSize,
                  barWidth = barWidth,
                  ruleWidth = ruleWidth,
                  ruleHeight = ruleHeight,
                  cornerRadius = corner,
                  padH = cardPadH,
                  padV = cardPadV,
                  fillWidth = gridWidth,
                )
              }
            }
          }
        }
      } else {
        Row(
          Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(stackGap),
          verticalAlignment = Alignment.Bottom,
        ) {
          slots.forEach { slot ->
            Box(Modifier.weight(1f), contentAlignment = Alignment.BottomStart) {
              SpeakerLowerThirdCard(
                name = slot.name,
                description = slot.description,
                palette = palette,
                nameSize = nameSize,
                descSize = descSize,
                barWidth = barWidth,
                ruleWidth = ruleWidth,
                ruleHeight = ruleHeight,
                cornerRadius = corner,
                padH = cardPadH,
                padV = cardPadV,
                fillWidth = gridWidth,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SpeakerLowerThirdCard(
  name: String,
  description: String,
  palette: OverlayPalette,
  nameSize: TextUnit,
  descSize: TextUnit,
  barWidth: Dp,
  ruleWidth: Dp,
  ruleHeight: Dp,
  cornerRadius: Dp,
  padH: Dp,
  padV: Dp,
  fillWidth: Boolean,
) {
  Row(
    Modifier
      .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
      .height(IntrinsicSize.Min)
      .clip(RoundedCornerShape(topEnd = cornerRadius, bottomEnd = cornerRadius)),
  ) {
    Box(
      Modifier
        .width(barWidth)
        .fillMaxHeight()
        .background(palette.ruleColor)
    )
    Column(
      Modifier
        .then(if (fillWidth) Modifier.weight(1f) else Modifier)
        .background(OverlayPaperBg.copy(alpha = 0.985f))
        .border(
          0.75.dp,
          OverlaySpeakerBorder,
          RoundedCornerShape(topEnd = cornerRadius, bottomEnd = cornerRadius),
        )
        .padding(horizontal = padH, vertical = padV),
    ) {
      if (name.isNotBlank()) {
        Text(
          text = name,
          color = palette.monthTitle,
          fontSize = nameSize,
          lineHeight = nameSize * 1.14f,
          fontWeight = FontWeight.Bold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (description.isNotBlank()) {
        Spacer(Modifier.height(padV * 0.45f))
        Box(
          Modifier
            .width(ruleWidth)
            .height(ruleHeight)
            .background(palette.ruleColor)
        )
        Spacer(Modifier.height(padV * 0.45f))
        Text(
          text = description,
          color = OverlayInkSoft,
          fontSize = descSize,
          lineHeight = descSize * 1.25f,
          maxLines = 3,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
internal fun MiniQrOverlayScene(
  state: RemoteState,
  palette: OverlayPalette,
  canvasScale: Float,
  userTypeScale: Float,
  compactThumb: Boolean,
) {
  val context = LocalContext.current
  val res = state.overlay.resource
  val label = res.label.ifBlank { context.str(R.string.overlay_material_for_reading) }
  val title = res.title.ifBlank { state.overlay.resourceTitle }.ifBlank { label }
  val subtitle = res.subtitle
  val caption = res.caption.ifBlank { context.str(R.string.overlay_read_on_site) }
  val qrBitmap = remember(res.url) { createQrBitmap(res.url, 360) }

  Box(Modifier.fillMaxSize().background(OverlayPaperBg)) {
    val stripeHeight = if (compactThumb) 2.dp else 13f.pxDp(canvasScale, 2.dp)
    Box(Modifier.fillMaxWidth().height(stripeHeight).background(palette.monthLine))

    if (compactThumb) {
      Row(
        Modifier.fillMaxSize().padding(horizontal = 5.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
      ) {
        Text(
          text = title,
          color = palette.monthTitle,
          fontSize = 7.5.sp,
          lineHeight = 9.sp,
          fontWeight = FontWeight.Bold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Box(
          Modifier
            .size(24.dp)
            .border(0.75.dp, OverlayCardBorder)
            .background(OverlayPaperBg)
            .padding(2.dp),
          contentAlignment = Alignment.Center,
        ) {
          QrBitmapOrIcon(qrBitmap = qrBitmap, iconSize = 18.dp)
        }
      }
    } else {
      val padH = 190f.pxDp(canvasScale, 16.dp)
      val gap = 90f.pxDp(canvasScale, 10.dp)

      Row(
        Modifier.fillMaxSize().padding(horizontal = padH, vertical = 64f.pxDp(canvasScale, 8.dp)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gap),
      ) {
        Column(
          Modifier.weight(1f),
          verticalArrangement = Arrangement.Center,
        ) {
          Text(
            text = label.uppercase(),
            color = palette.monthAccent,
            fontSize = (32f * userTypeScale).pxSp(canvasScale, 6.5f),
            fontWeight = FontWeight.Bold,
            letterSpacing = (4.5f * userTypeScale).pxSp(canvasScale, 0.5f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(Modifier.height(20f.pxDp(canvasScale, 3.dp)))
          Text(
            text = title,
            color = palette.monthTitle,
            fontSize = (82f * userTypeScale).pxSp(canvasScale, 11f),
            lineHeight = (86f * userTypeScale).pxSp(canvasScale, 12f),
            fontWeight = FontWeight.Bold,
            letterSpacing = (-2f * userTypeScale).pxSp(canvasScale, -0.2f),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
          )
          if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(32f.pxDp(canvasScale, 4.dp)))
            Box(
              Modifier
                .width(200f.pxDp(canvasScale, 24.dp))
                .height(4f.pxDp(canvasScale, 1.5.dp))
                .background(palette.ruleColor)
            )
            Spacer(Modifier.height(24f.pxDp(canvasScale, 4.dp)))
            Text(
              text = subtitle,
              color = palette.monthMeta,
              fontSize = (36f * userTypeScale).pxSp(canvasScale, 7f),
              lineHeight = (48f * userTypeScale).pxSp(canvasScale, 9f),
              maxLines = 3,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        Surface(
          shape = RoundedCornerShape(0.dp),
          color = OverlayPaperBg,
          border = BorderStroke(1.dp, OverlayCardBorder),
          modifier = Modifier.weight(0.64f),
        ) {
          Row(Modifier.height(IntrinsicSize.Min)) {
            Box(
              Modifier
                .width(10f.pxDp(canvasScale, 2.5.dp))
                .fillMaxHeight()
                .background(palette.monthLine)
            )
            Column(
              Modifier
                .weight(1f)
                .padding(
                  horizontal = 42f.pxDp(canvasScale, 6.dp),
                  vertical = 36f.pxDp(canvasScale, 6.dp),
                ),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Box(
                Modifier.fillMaxWidth().aspectRatio(1f),
                contentAlignment = Alignment.Center,
              ) {
                QrBitmapOrIcon(qrBitmap = qrBitmap, iconSize = 140f.pxDp(canvasScale, 36.dp))
              }
              if (caption.isNotBlank()) {
                Spacer(Modifier.height(18f.pxDp(canvasScale, 4.dp)))
                Text(
                  text = caption.uppercase(),
                  color = palette.monthMeta,
                  fontSize = (28f * userTypeScale).pxSp(canvasScale, 6f),
                  fontWeight = FontWeight.Bold,
                  letterSpacing = (3.6f * userTypeScale).pxSp(canvasScale, 0.4f),
                  textAlign = TextAlign.Center,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
internal fun QrBitmapOrIcon(qrBitmap: Bitmap?, iconSize: Dp) {
  if (qrBitmap != null) {
    Image(
      bitmap = remember(qrBitmap) { qrBitmap.asImageBitmap() },
      contentDescription = null,
      contentScale = ContentScale.Fit,
      modifier = Modifier.fillMaxSize(),
    )
  } else {
    Icon(
      Icons.Rounded.QrCode2,
      contentDescription = null,
      tint = OverlayInk,
      modifier = Modifier.size(iconSize),
    )
  }
}

@Composable
internal fun SectionGlyphSquare(
  iconKey: String,
  background: Color,
  size: Dp,
) {
  Box(
    Modifier.size(size).background(background),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(Modifier.fillMaxSize(0.74f)) {
      drawSectionFallbackGlyph(iconKey)
    }
  }
}

/** Vetores equivalentes aos SVGs de fallbackIcons (`src/web/overlay.js:126-134`). */
private fun DrawScope.drawSectionFallbackGlyph(iconKey: String) {
  val sx = size.width / 100f
  val sy = size.height / 100f
  val stroke = Stroke(
    width = 5.5f * minOf(sx, sy),
    cap = StrokeCap.Round,
    join = StrokeJoin.Round,
  )
  fun pt(x: Float, y: Float) = Offset(x * sx, y * sy)

  when (iconKey) {
    "treasures" -> {
      val outer = Path().apply {
        moveTo(50f * sx, 8f * sy)
        lineTo(91f * sx, 50f * sy)
        lineTo(50f * sx, 92f * sy)
        lineTo(9f * sx, 50f * sy)
        close()
      }
      val inner = Path().apply {
        moveTo(50f * sx, 8f * sy)
        lineTo(64f * sx, 50f * sy)
        lineTo(50f * sx, 92f * sy)
        lineTo(36f * sx, 50f * sy)
        close()
      }
      drawPath(outer, Color.White, style = stroke)
      drawPath(inner, Color.White, style = stroke)
      drawLine(Color.White, pt(9f, 50f), pt(91f, 50f), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }

    "ministry" -> {
      drawLine(Color.White, pt(50f, 88f), pt(50f, 17f), strokeWidth = stroke.width, cap = StrokeCap.Round)
      val leaves = Path().apply {
        moveTo(50f * sx, 40f * sy)
        cubicTo(28f * sx, 36f * sy, 25f * sx, 21f * sy, 29f * sx, 12f * sy)
        cubicTo(44f * sx, 14f * sy, 51f * sx, 24f * sy, 50f * sx, 40f * sy)
        moveTo(50f * sx, 55f * sy)
        cubicTo(72f * sx, 51f * sy, 75f * sx, 36f * sy, 71f * sx, 27f * sy)
        cubicTo(56f * sx, 29f * sy, 49f * sx, 39f * sy, 50f * sx, 55f * sy)
        moveTo(50f * sx, 70f * sy)
        cubicTo(31f * sx, 67f * sy, 27f * sx, 54f * sy, 30f * sx, 45f * sy)
        cubicTo(44f * sx, 47f * sy, 51f * sx, 56f * sy, 50f * sx, 70f * sy)
        moveTo(50f * sx, 84f * sy)
        cubicTo(68f * sx, 81f * sy, 72f * sx, 70f * sy, 69f * sx, 61f * sy)
        cubicTo(55f * sx, 63f * sy, 49f * sx, 71f * sy, 50f * sx, 84f * sy)
      }
      drawPath(leaves, Color.White, style = stroke)
    }

    "life" -> {
      val body = Path().apply {
        moveTo(21f * sx, 64f * sy)
        cubicTo(21f * sx, 46f * sy, 36f * sx, 33f * sy, 54f * sx, 33f * sy)
        cubicTo(71f * sx, 33f * sy, 83f * sx, 44f * sy, 83f * sx, 58f * sy)
        cubicTo(83f * sx, 72f * sy, 71f * sx, 83f * sy, 52f * sx, 83f * sy)
        lineTo(33f * sx, 83f * sy)
        cubicTo(26f * sx, 83f * sy, 21f * sx, 75f * sy, 21f * sx, 64f * sy)
      }
      val head = Path().apply {
        moveTo(29f * sx, 55f * sy)
        cubicTo(18f * sx, 47f * sy, 12f * sx, 55f * sy, 12f * sx, 65f * sy)
        cubicTo(12f * sx, 73f * sy, 20f * sx, 78f * sy, 29f * sx, 73f * sy)
        moveTo(72f * sx, 44f * sy)
        cubicTo(82f * sx, 31f * sy, 93f * sx, 40f * sy, 88f * sx, 51f * sy)
      }
      drawPath(body, Color.White, style = stroke)
      drawPath(head, Color.White, style = stroke)
      drawCircle(Color.White, radius = 3f * minOf(sx, sy), center = pt(63f, 53f))
      drawLine(Color.White, pt(39f, 82f), pt(39f, 90f), strokeWidth = stroke.width, cap = StrokeCap.Round)
      drawLine(Color.White, pt(66f, 82f), pt(66f, 90f), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }

    "watchtower" -> {
      drawLine(Color.White, pt(50f, 6f), pt(50f, 12f), strokeWidth = stroke.width, cap = StrokeCap.Round)
      val roof = Path().apply {
        moveTo(24f * sx, 27f * sy)
        lineTo(50f * sx, 12f * sy)
        lineTo(76f * sx, 27f * sy)
        close()
      }
      drawPath(roof, Color.White, style = stroke)
      val tower = Path().apply {
        moveTo(30f * sx, 27f * sy)
        lineTo(30f * sx, 44f * sy)
        lineTo(70f * sx, 44f * sy)
        lineTo(70f * sx, 27f * sy)
        moveTo(38f * sx, 44f * sy)
        lineTo(41f * sx, 92f * sy)
        lineTo(59f * sx, 92f * sy)
        lineTo(62f * sx, 44f * sy)
      }
      drawPath(tower, Color.White, style = stroke)
      drawLine(Color.White, pt(28f, 92f), pt(72f, 92f), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }

    else -> {
      drawCircle(
        color = Color.White,
        radius = 34f * minOf(sx, sy),
        center = pt(50f, 50f),
        style = stroke,
      )
      drawLine(Color.White, pt(50f, 29f), pt(50f, 71f), strokeWidth = stroke.width, cap = StrokeCap.Round)
      drawLine(Color.White, pt(29f, 50f), pt(71f, 50f), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }
  }
}

@Composable
internal fun MiniMediaOverlayStage(
  state: RemoteState,
  host: String,
  title: String,
  isImage: Boolean,
  playing: Boolean,
  accentColor: Color,
  compactThumb: Boolean,
) {
  Box(Modifier.fillMaxSize().background(OverlayStageBg)) {
    if (host.isNotBlank()) {
      MediaPreviewImage(
        host = host,
        item =
          remember(
            state.overlay.video.sessionId,
            state.overlay.video.url,
            state.overlay.video.title,
            state.overlay.video.poster,
          ) { onAirMediaItem(state) },
      )
    }
    Box(Modifier.fillMaxSize().background(Color(0x44000000)))
    Surface(
      shape = RoundedCornerShape(if (compactThumb) 4.dp else 8.dp),
      color = Color(0xCC171A1B),
      modifier =
        Modifier
          .align(Alignment.BottomStart)
          .padding(if (compactThumb) 4.dp else 12.dp),
    ) {
      Row(
        Modifier.padding(
          horizontal = if (compactThumb) 5.dp else 10.dp,
          vertical = if (compactThumb) 2.dp else 6.dp,
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compactThumb) 3.dp else 6.dp),
      ) {
        Icon(
          if (isImage) Icons.Rounded.Image else Icons.Rounded.PlayArrow,
          contentDescription = null,
          tint = accentColor,
          modifier = Modifier.size(if (compactThumb) 10.dp else 16.dp),
        )
        Text(
          text = title,
          color = Color(0xFFF4F1EA),
          fontSize = if (compactThumb) 7.5.sp else 13.sp,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false),
        )
        if (!isImage && !compactThumb) {
          Text(
            text = if (playing) "▶" else "❚❚",
            color = accentColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
          )
        }
      }
    }
  }
}
