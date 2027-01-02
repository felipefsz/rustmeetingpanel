package com.example.ui.remote

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.RemoteState
import com.example.core.createQrBitmap
import com.example.core.obj
import com.example.core.str
import com.example.ui.str

@Composable
internal fun MiniHiddenStage(title: String, compactThumb: Boolean) {
  Box(
    Modifier.fillMaxSize().background(OverlayStageBg),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(if (compactThumb) 2.dp else 6.dp),
    ) {
      Icon(
        Icons.Rounded.VisibilityOff,
        contentDescription = null,
        tint = Color(0xFF9AA3A2),
        modifier = Modifier.size(if (compactThumb) 16.dp else 26.dp),
      )
      if (!compactThumb) {
        Text(
          text = title,
          color = Color(0xFFB5BEBC),
          fontSize = 13.sp,
          fontWeight = FontWeight.Medium,
        )
      }
    }
  }
}

@Composable
internal fun MiniCoverOverlayScene(
  state: RemoteState,
  host: String,
  palette: OverlayPalette,
  canvasScale: Float,
  coverTypeScale: Float,
  compactThumb: Boolean,
) {
  val context = LocalContext.current
  val meeting = state.meeting
  val isWeekend = meeting?.isWeekend == true
  val coverLabel =
    context.str(if (isWeekend) R.string.overlay_weekend_meeting else R.string.overlay_midweek_meeting)
  val readingLabel =
    context.str(if (isWeekend) R.string.overlay_study_text else R.string.overlay_bible_reading)
  val pubPeriod =
    meeting?.raw?.obj("publication")?.str("period").orEmpty().ifBlank {
      context.str(if (isWeekend) R.string.overlay_watchtower_study else R.string.overlay_meeting_workbook)
    }
  val dateRange = meeting?.dateRange.orEmpty()
  val bibleReading = meeting?.bibleReading.orEmpty()
  val artCandidate = remember(meeting) { resolveCoverArtCandidates(meeting).firstOrNull().orEmpty() }
  val hasArt = host.isNotBlank() && artCandidate.isNotBlank()

  Box(Modifier.fillMaxSize().background(OverlayPaperBg)) {
    val stripeHeight = if (compactThumb) 2.dp else 18f.pxDp(canvasScale, 2.dp)
    Box(Modifier.fillMaxWidth().height(stripeHeight).background(palette.monthLine))

    if (compactThumb) {
      Row(
        Modifier.fillMaxSize().padding(start = 5.dp, end = 4.dp, top = 4.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Column(
          Modifier.weight(1.1f),
          verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
          Text(
            text = coverLabel.uppercase(),
            color = palette.monthAccent,
            fontSize = 4.5.sp,
            lineHeight = 5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = dateRange.ifBlank { pubPeriod }.uppercase(),
            color = palette.monthTitle,
            fontSize = 7.sp,
            lineHeight = 7.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Box(Modifier.width(14.dp).height(1.dp).background(palette.ruleColor))
        }
        if (hasArt) {
          Box(
            Modifier
              .weight(0.72f)
              .fillMaxHeight()
              .border(0.5.dp, OverlayCardBorder),
            contentAlignment = Alignment.Center,
          ) {
            MediaPreviewImage(
              host = host,
              raw = artCandidate,
              isImage = true,
              title = dateRange,
              contentScale = ContentScale.Fit,
            )
          }
        }
      }
    } else {
      val padTop = (110f - coverTypeScale * 30f).pxDp(canvasScale, 10.dp)
      val padH = (190f - coverTypeScale * 52f).pxDp(canvasScale, 14.dp)
      val padBottom = (96f - coverTypeScale * 28f).pxDp(canvasScale, 10.dp)
      val gap = (120f - coverTypeScale * 40f).pxDp(canvasScale, 10.dp)
      val leftShare = (0.40f + coverTypeScale * 0.19f).coerceIn(0.48f, 0.64f)

      Row(
        Modifier.fillMaxSize().padding(start = padH, end = padH, top = padTop, bottom = padBottom),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gap),
      ) {
        Column(
          Modifier.weight(leftShare),
          verticalArrangement = Arrangement.Center,
        ) {
          if (meeting != null) {
            Text(
              text = coverLabel.uppercase(),
              color = palette.monthAccent,
              fontSize = (38f * coverTypeScale).pxSp(canvasScale, 7f),
              lineHeight = (44f * coverTypeScale).pxSp(canvasScale, 8f),
              fontWeight = FontWeight.Bold,
              letterSpacing = (3.8f * coverTypeScale).pxSp(canvasScale, 0.4f),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (dateRange.isNotBlank()) {
              Spacer(Modifier.height(24f.pxDp(canvasScale, 4.dp)))
              Text(
                text = dateRange.uppercase(),
                color = palette.monthTitle,
                fontSize = (100f * coverTypeScale).pxSp(canvasScale, 14f),
                lineHeight = (104f * coverTypeScale).pxSp(canvasScale, 15f),
                fontWeight = FontWeight.Bold,
                letterSpacing = (-2.5f * coverTypeScale).pxSp(canvasScale, -0.3f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
            if (bibleReading.isNotBlank()) {
              Spacer(Modifier.height(35f.pxDp(canvasScale, 6.dp)))
              Text(
                text = readingLabel.uppercase(),
                color = OverlaySubtleGray,
                fontSize = (36f * coverTypeScale).pxSp(canvasScale, 6.5f),
                lineHeight = (41f * coverTypeScale).pxSp(canvasScale, 7.5f),
                fontWeight = FontWeight.Bold,
                letterSpacing = (3.6f * coverTypeScale).pxSp(canvasScale, 0.4f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Spacer(Modifier.height(7f.pxDp(canvasScale, 2.dp)))
              Text(
                text = bibleReading.uppercase(),
                color = palette.monthTitle,
                fontSize = (72f * coverTypeScale).pxSp(canvasScale, 10.5f),
                lineHeight = (76f * coverTypeScale).pxSp(canvasScale, 11.5f),
                fontWeight = FontWeight.Bold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Spacer(Modifier.height(43f.pxDp(canvasScale, 6.dp)))
            Box(
              Modifier
                .width(206f.pxDp(canvasScale, 24.dp))
                .height(5f.pxDp(canvasScale, 1.5.dp))
                .background(palette.ruleColor)
            )
            Spacer(Modifier.height(26f.pxDp(canvasScale, 4.dp)))
            Text(
              text = pubPeriod.uppercase(),
              color = palette.monthMeta,
              fontSize = (36f * coverTypeScale).pxSp(canvasScale, 6.5f),
              lineHeight = (41f * coverTypeScale).pxSp(canvasScale, 7.5f),
              fontWeight = FontWeight.Bold,
              letterSpacing = (3.6f * coverTypeScale).pxSp(canvasScale, 0.4f),
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        Box(
          Modifier
            .weight(1f - leftShare)
            .fillMaxHeight(),
          contentAlignment = Alignment.Center,
        ) {
          if (hasArt) {
            Box(
              Modifier
                .fillMaxSize()
                .border(1.dp, OverlayCardBorder),
              contentAlignment = Alignment.Center,
            ) {
              MediaPreviewImage(
                host = host,
                raw = artCandidate,
                isImage = true,
                title = dateRange,
                contentScale = ContentScale.Fit,
              )
            }
          } else {
            Box(
              Modifier
                .fillMaxHeight(0.84f)
                .aspectRatio(0.75f)
                .border(1.dp, OverlayCardBorder)
                .background(palette.monthLine.copy(alpha = 0.08f)),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                Icons.Rounded.AutoStories,
                contentDescription = null,
                tint = palette.monthLine.copy(alpha = 0.72f),
                modifier = Modifier.size(120f.pxDp(canvasScale, 24.dp)),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
internal fun MiniYearTextOverlayScene(
  rawYearText: String,
  palette: OverlayPalette,
  canvasScale: Float,
  coverTypeScale: Float,
  compactThumb: Boolean,
) {
  val context = LocalContext.current
  val parts = remember(rawYearText) { splitYearText(rawYearText) }
  val label = context.str(R.string.overlay_year_text_label)

  Box(Modifier.fillMaxSize().background(OverlayPaperBg)) {
    val stripeHeight = if (compactThumb) 2.dp else 18f.pxDp(canvasScale, 2.dp)
    Box(Modifier.fillMaxWidth().height(stripeHeight).background(palette.monthLine))

    Column(
      Modifier
        .fillMaxSize()
        .padding(
          horizontal = if (compactThumb) 6.dp else 192f.pxDp(canvasScale, 16.dp),
          vertical = if (compactThumb) 5.dp else 86f.pxDp(canvasScale, 10.dp),
        ),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Text(
        text = label.uppercase(),
        color = palette.monthAccent,
        fontSize = if (compactThumb) 4.8.sp else (40f * coverTypeScale).pxSp(canvasScale, 7f),
        fontWeight = FontWeight.Bold,
        letterSpacing = if (compactThumb) 0.5.sp else (8.8f * coverTypeScale).pxSp(canvasScale, 0.8f),
        textAlign = TextAlign.Center,
        maxLines = 1,
      )
      Spacer(Modifier.height(if (compactThumb) 2.dp else 32f.pxDp(canvasScale, 4.dp)))
      Box(
        Modifier
          .width(if (compactThumb) 16.dp else 206f.pxDp(canvasScale, 24.dp))
          .height(if (compactThumb) 1.dp else 5f.pxDp(canvasScale, 1.5.dp))
          .background(palette.ruleColor)
      )
      Spacer(Modifier.height(if (compactThumb) 3.dp else 44f.pxDp(canvasScale, 5.dp)))
      if (parts.quote.isNotBlank()) {
        Text(
          text = parts.quote,
          color = palette.monthTitle,
          fontSize = if (compactThumb) 7.sp else (78f * coverTypeScale).pxSp(canvasScale, 11f),
          lineHeight = if (compactThumb) 8.5.sp else (100f * coverTypeScale).pxSp(canvasScale, 14f),
          fontWeight = FontWeight.Bold,
          fontFamily = FontFamily.Serif,
          textAlign = TextAlign.Center,
          maxLines = if (compactThumb) 2 else 4,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (!compactThumb && parts.reference.isNotBlank()) {
        Spacer(Modifier.height(40f.pxDp(canvasScale, 5.dp)))
        Text(
          text = "— ${parts.reference}",
          color = palette.monthMeta,
          fontSize = (54f * coverTypeScale).pxSp(canvasScale, 9f),
          fontWeight = FontWeight.Bold,
          fontFamily = FontFamily.Serif,
          textAlign = TextAlign.Center,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
internal fun MiniPartOverlayScene(
  state: RemoteState,
  host: String,
  palette: OverlayPalette,
  canvasScale: Float,
  userTypeScale: Float,
  compactThumb: Boolean,
) {
  val context = LocalContext.current
  val data = remember(state) { resolvePartViewData(state) }
  val hasRightColumn =
    (data.showPartImage && host.isNotBlank()) || data.showPartQr

  Box(Modifier.fillMaxSize().background(OverlayPaperBg)) {
    if (compactThumb) {
      Column(
        Modifier.fillMaxSize().padding(horizontal = 5.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
      ) {
        Row(
          Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
          SectionGlyphSquare(
            iconKey = data.iconKey,
            background = data.sectionColor,
            size = 8.dp,
          )
          Box(Modifier.weight(1f).height(1.5.dp).background(data.sectionColor))
        }
        Row(
          Modifier.weight(1f).fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            if (data.showTitle && data.title.isNotBlank()) {
              Text(
                text = data.title,
                color = data.sectionColor,
                fontSize = 7.5.sp,
                lineHeight = 9.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
          if (data.showPartImage && host.isNotBlank()) {
            Box(
              Modifier
                .width(26.dp)
                .aspectRatio(16f / 9f)
                .background(if (data.isSvgImage) OverlayPaperBg else OverlayPartImageBg)
                .then(
                  if (data.isSvgImage) Modifier.border(0.5.dp, palette.monthLine)
                  else Modifier
                )
            ) {
              MediaPreviewImage(
                host = host,
                raw = data.imagePath,
                isImage = true,
                title = data.title,
                contentScale = if (data.isSvgImage) ContentScale.Fit else ContentScale.Crop,
              )
            }
          }
        }
      }
    } else {
      val padTop = 72f.pxDp(canvasScale, 10.dp)
      val padH = 154f.pxDp(canvasScale, 14.dp)
      val padBottom = 74f.pxDp(canvasScale, 10.dp)
      val rowGap = 42f.pxDp(canvasScale, 6.dp)
      val colGap = 96f.pxDp(canvasScale, 10.dp)

      Column(
        Modifier.fillMaxSize().padding(start = padH, end = padH, top = padTop, bottom = padBottom),
        verticalArrangement = Arrangement.spacedBy(rowGap),
      ) {
        Row(
          Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(22f.pxDp(canvasScale, 5.dp)),
        ) {
          SectionGlyphSquare(
            iconKey = data.iconKey,
            background = data.sectionColor,
            size = 76f.pxDp(canvasScale, 14.dp),
          )
          if (data.sectionLabel.isNotBlank()) {
            Text(
              text = data.sectionLabel.uppercase(),
              color = data.sectionColor,
              fontSize = (50f * userTypeScale).pxSp(canvasScale, 8.5f),
              lineHeight = (51f * userTypeScale).pxSp(canvasScale, 9f),
              fontWeight = FontWeight.Bold,
              letterSpacing = (0.75f * userTypeScale).pxSp(canvasScale, 0.2f),
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.widthIn(max = 800f.pxDp(canvasScale, 140.dp)),
            )
          }
          Box(
            Modifier
              .weight(1f)
              .height(4f.pxDp(canvasScale, 1.5.dp))
              .background(data.sectionColor)
          )
        }

        Row(
          Modifier.weight(1f).fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(colGap),
        ) {
          val copyWeight = when {
            data.showPartImage && data.showPartQr -> 1f
            hasRightColumn -> 1.08f
            else -> 1f
          }
          Column(
            Modifier.weight(copyWeight),
            verticalArrangement = Arrangement.Center,
          ) {
            if (data.showTitle && data.title.isNotBlank()) {
              val titleBase = when {
                data.showStudyDetails && hasRightColumn -> 64f
                data.showStudyDetails -> 72f
                hasRightColumn -> 80f
                else -> 86f
              }
              Text(
                text = data.title,
                color = data.sectionColor,
                fontSize = (titleBase * userTypeScale).pxSp(canvasScale, 11f),
                lineHeight = (titleBase * 1.08f * userTypeScale).pxSp(canvasScale, 12.5f),
                fontWeight = FontWeight.Bold,
                letterSpacing = (-1.8f * userTypeScale).pxSp(canvasScale, -0.2f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
              )
            }

            if (data.showStudyDetails) {
              Spacer(Modifier.height(26f.pxDp(canvasScale, 4.dp)))
              if (data.studyBook.isNotBlank()) {
                Text(
                  text = data.studyBook.uppercase(),
                  color = palette.monthMeta,
                  fontSize = (38f * userTypeScale).pxSp(canvasScale, 7f),
                  lineHeight = (44f * userTypeScale).pxSp(canvasScale, 8f),
                  fontWeight = FontWeight.Bold,
                  letterSpacing = (2.8f * userTypeScale).pxSp(canvasScale, 0.3f),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              if (data.studyContext.isNotBlank()) {
                Spacer(Modifier.height(18f.pxDp(canvasScale, 3.dp)))
                Text(
                  text = data.studyContext.uppercase(),
                  color = data.sectionColor,
                  fontSize = (42f * userTypeScale).pxSp(canvasScale, 7.5f),
                  lineHeight = (48f * userTypeScale).pxSp(canvasScale, 8.5f),
                  fontWeight = FontWeight.Bold,
                  letterSpacing = (3f * userTypeScale).pxSp(canvasScale, 0.3f),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              if (data.studyTitle.isNotBlank()) {
                Spacer(Modifier.height(12f.pxDp(canvasScale, 2.dp)))
                Text(
                  text = data.studyTitle,
                  color = data.sectionColor,
                  fontSize = ((if (hasRightColumn) 54f else 60f) * userTypeScale).pxSp(canvasScale, 9f),
                  lineHeight = ((if (hasRightColumn) 58f else 64f) * userTypeScale).pxSp(canvasScale, 10f),
                  fontWeight = FontWeight.Bold,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }

            if (data.showDuration || data.showDetail) {
              Spacer(
                Modifier.height(
                  (if (data.showStudyDetails) 24f else 32f).pxDp(canvasScale, 4.dp)
                )
              )
              if (data.showDuration) {
                Text(
                  text = "(${data.durationText})",
                  color = OverlayInk,
                  fontSize = ((if (data.showStudyDetails) 38f else 44f) * userTypeScale).pxSp(canvasScale, 7.5f),
                  lineHeight = ((if (data.showStudyDetails) 42f else 48f) * userTypeScale).pxSp(canvasScale, 8.5f),
                  fontWeight = FontWeight.ExtraBold,
                  maxLines = 1,
                )
              }
              if (data.showDetail) {
                if (data.showDuration) Spacer(Modifier.height(14f.pxDp(canvasScale, 2.dp)))
                Text(
                  text = data.detailText,
                  color = OverlayInk,
                  fontSize = ((if (data.showStudyDetails) 40f else 46f) * userTypeScale).pxSp(canvasScale, 7.5f),
                  lineHeight = ((if (data.showStudyDetails) 51f else 58f) * userTypeScale).pxSp(canvasScale, 9.5f),
                  fontWeight = FontWeight.Normal,
                  maxLines = 4,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }

          if (hasRightColumn) {
            val rightWeight = if (data.showPartImage && data.showPartQr) 1f else 0.92f
            val caption = data.qrCaption.ifBlank { context.str(R.string.overlay_read_on_site) }
            Column(
              Modifier.weight(rightWeight).fillMaxHeight(),
              verticalArrangement = Arrangement.Center,
            ) {
              if (data.showPartImage && data.showPartQr) {
                Box(
                  Modifier
                    .weight(1.28f)
                    .fillMaxWidth()
                    .background(if (data.isSvgImage) OverlayPaperBg else OverlayPartImageBg),
                ) {
                  PartImageFrame(
                    host = host,
                    path = data.imagePath,
                    isSvg = data.isSvgImage,
                    title = data.title,
                    accentColor = palette.monthLine,
                    canvasScale = canvasScale,
                  )
                }
                Spacer(Modifier.height(16f.pxDp(canvasScale, 4.dp)))
                Box(Modifier.weight(0.72f).fillMaxWidth()) {
                  InlineQrCard(
                    url = data.qrUrl,
                    caption = caption,
                    palette = palette,
                    canvasScale = canvasScale,
                    userTypeScale = userTypeScale,
                    compactMode = true,
                  )
                }
              } else if (data.showPartImage) {
                PartImageFrame(
                  host = host,
                  path = data.imagePath,
                  isSvg = data.isSvgImage,
                  title = data.title,
                  accentColor = palette.monthLine,
                  canvasScale = canvasScale,
                  modifier =
                    if (data.isSvgImage) Modifier.fillMaxSize()
                    else Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                )
              } else if (data.showPartQr) {
                InlineQrCard(
                  url = data.qrUrl,
                  caption = caption,
                  palette = palette,
                  canvasScale = canvasScale,
                  userTypeScale = userTypeScale,
                  compactMode = false,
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
private fun PartImageFrame(
  host: String,
  path: String,
  isSvg: Boolean,
  title: String,
  accentColor: Color,
  canvasScale: Float,
  modifier: Modifier = Modifier,
) {
  if (isSvg) {
    Row(
      modifier
        .background(OverlayPaperBg)
        .height(IntrinsicSize.Min)
    ) {
      Box(Modifier.width(10f.pxDp(canvasScale, 2.dp)).fillMaxHeight().background(accentColor))
      Box(
        Modifier.weight(1f).fillMaxHeight().padding(28f.pxDp(canvasScale, 6.dp)),
        contentAlignment = Alignment.Center,
      ) {
        MediaPreviewImage(
          host = host,
          raw = path,
          isImage = true,
          title = title,
          contentScale = ContentScale.Fit,
        )
      }
    }
  } else {
    Box(
      modifier.background(OverlayPartImageBg),
      contentAlignment = Alignment.Center,
    ) {
      MediaPreviewImage(
        host = host,
        raw = path,
        isImage = true,
        title = title,
        contentScale = ContentScale.Crop,
      )
    }
  }
}

@Composable
private fun InlineQrCard(
  url: String,
  caption: String,
  palette: OverlayPalette,
  canvasScale: Float,
  userTypeScale: Float,
  compactMode: Boolean,
) {
  val qrBitmap = remember(url) { createQrBitmap(url, 360) }
  Surface(
    shape = RoundedCornerShape(0.dp),
    color = OverlayPaperBg,
    border = BorderStroke(1.dp, OverlayCardBorder),
    modifier = Modifier.fillMaxSize(),
  ) {
    Row(Modifier.fillMaxSize()) {
      Box(Modifier.width(10f.pxDp(canvasScale, 2.dp)).fillMaxHeight().background(palette.monthLine))
      Column(
        Modifier
          .weight(1f)
          .fillMaxHeight()
          .padding(
            horizontal = (if (compactMode) 14f else 36f).pxDp(canvasScale, 4.dp),
            vertical = (if (compactMode) 10f else 32f).pxDp(canvasScale, 4.dp),
          ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        Box(
          Modifier.weight(1f, fill = false).aspectRatio(1f),
          contentAlignment = Alignment.Center,
        ) {
          QrBitmapOrIcon(qrBitmap = qrBitmap, iconSize = 80f.pxDp(canvasScale, 18.dp))
        }
        Spacer(Modifier.height((if (compactMode) 6f else 18f).pxDp(canvasScale, 2.dp)))
        Text(
          text = caption.uppercase(),
          color = palette.monthMeta,
          fontSize = ((if (compactMode) 24f else 26f) * userTypeScale).pxSp(canvasScale, 5.5f),
          fontWeight = FontWeight.Bold,
          letterSpacing = (2.4f * userTypeScale).pxSp(canvasScale, 0.3f),
          textAlign = TextAlign.Center,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}
