package com.example.ui.remote

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.str
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.PanelMotion
import com.example.ui.theme.PanelRadius
import kotlin.math.abs

@Composable
internal fun HistoryLoadingSkeleton() {
  Column(
    Modifier.fillMaxWidth().testTag("history_loading_skeleton"),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    ShimmerBox(Modifier.fillMaxWidth().height(92.dp).clip(RoundedCornerShape(PanelRadius.card)))
    ShimmerBox(Modifier.fillMaxWidth().height(124.dp).clip(RoundedCornerShape(PanelRadius.card)))
    repeat(2) {
      ShimmerBox(Modifier.fillMaxWidth().height(68.dp).clip(RoundedCornerShape(PanelRadius.card)))
    }
  }
}

@Composable
internal fun PacingTrendChartCard(
  points: List<PacingTrendPoint>,
  summary: MeetingHistoryAggregate,
  entriesById: Map<String, MeetingHistoryEntry> = emptyMap(),
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  var selectedIndex by remember(points) { mutableStateOf<Int?>(null) }
  val avgText =
    if (summary.measuredMeetings > 0) formatSignedDelta(summary.averageDeltaSeconds) else "—"
  val cd = context.getString(R.string.history_trend_cd, points.size, avgText)
  val hairline = ext.hairline
  val onTrackColor = ext.online
  val aheadColor = ext.tealAccent
  val behindColor = ext.wine
  val mutedColor = ext.muted
  val selectedPoint = selectedIndex?.let { points.getOrNull(it) }
  val selectedEntry = selectedPoint?.let { entriesById[it.id] }

  Surface(
    shape = RoundedCornerShape(PanelRadius.card),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, ext.hairline),
    modifier = Modifier.fillMaxWidth().testTag("history_trend_chart"),
  ) {
    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Column(
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = cd },
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          text = context.str(R.string.history_trend_header).uppercase(),
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Bold,
          letterSpacing = 0.8.sp,
          color = ext.tealAccent,
        )
        Text(
          text = context.getString(R.string.history_trend_hint_interactive, points.size),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Canvas(
        modifier = Modifier.fillMaxWidth().height(92.dp),
      ) {
        val midY = size.height / 2f
        val maxBarHalf = (size.height / 2f) - 6.dp.toPx()
        val bandHalf = ((points.firstOrNull()?.toleranceRatio ?: 0.25f) * maxBarHalf).coerceAtLeast(3.dp.toPx())
        drawRect(
          color = onTrackColor.copy(alpha = 0.10f),
          topLeft = Offset(0f, midY - bandHalf),
          size = Size(size.width, bandHalf * 2f),
        )
        drawLine(
          color = hairline,
          start = Offset(0f, midY),
          end = Offset(size.width, midY),
          strokeWidth = 1.5.dp.toPx(),
        )
        val slotWidth = size.width / points.size.coerceAtLeast(1)
        val barWidth = (slotWidth * 0.48f).coerceIn(10.dp.toPx(), 28.dp.toPx())
        points.forEachIndexed { index, pt ->
          val cx = slotWidth * index + slotWidth / 2f
          val isSelected = selectedIndex == index
          val hasSelection = selectedIndex != null
          val baseColor = pacingToneColor(pt.tone, onTrackColor, aheadColor, behindColor, mutedColor)
          val barColor = if (!hasSelection || isSelected) baseColor else baseColor.copy(alpha = 0.35f)
          val rawHalf = abs(pt.normalizedRatio) * maxBarHalf
          val barHeight = rawHalf.coerceAtLeast(5.dp.toPx())
          val topY =
            when {
              pt.deltaSeconds > 0 -> midY - barHeight
              pt.deltaSeconds < 0 -> midY
              else -> midY - 2.5.dp.toPx()
            }
          if (isSelected) {
            drawRoundRect(
              color = baseColor.copy(alpha = 0.16f),
              topLeft = Offset(cx - barWidth / 2f - 4.dp.toPx(), 2.dp.toPx()),
              size = Size(barWidth + 8.dp.toPx(), size.height - 4.dp.toPx()),
              cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
            )
          }
          drawRoundRect(
            color = barColor,
            topLeft = Offset(cx - barWidth / 2f, topY),
            size = Size(barWidth, barHeight),
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
          )
        }
      }

      Row(Modifier.fillMaxWidth()) {
        points.forEachIndexed { index, pt ->
          val isSelected = selectedIndex == index
          val labelColor = pacingToneColor(pt.tone, onTrackColor, aheadColor, behindColor, mutedColor)
          val barCd =
            context.getString(
              R.string.history_trend_bar_cd,
              pt.label,
              formatSignedDelta(pt.deltaSeconds),
            )
          Column(
            modifier =
              Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (isSelected) labelColor.copy(alpha = 0.12f) else Color.Transparent)
                .clickable(role = Role.Button) {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  selectedIndex = if (selectedIndex == index) null else index
                }
                .padding(vertical = 4.dp, horizontal = 2.dp)
                .semantics(mergeDescendants = true) { contentDescription = barCd }
                .testTag("history_trend_bar_$index"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            Text(
              text = formatSignedDelta(pt.deltaSeconds),
              style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum", fontSize = 11.sp),
              fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
              color = labelColor,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              textAlign = TextAlign.Center,
            )
            Text(
              text = pt.label,
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
              color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
              fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              textAlign = TextAlign.Center,
            )
          }
        }
      }

      AnimatedVisibility(visible = selectedPoint != null, enter = expandVertically(tween(PanelMotion.STANDARD_MS, easing = PanelMotion.ease)) + fadeIn(tween(PanelMotion.QUICK_MS, easing = PanelMotion.ease)), exit = shrinkVertically(tween(PanelMotion.EXIT_MS, easing = PanelMotion.easeExit)) + fadeOut(tween(PanelMotion.QUICK_MS, easing = PanelMotion.easeExit))) {
        if (selectedPoint != null) {
          val toneColor = pacingToneColor(selectedPoint.tone, onTrackColor, aheadColor, behindColor, mutedColor)
          val label =
            selectedEntry?.dateRange?.ifBlank { selectedEntry.date }.orEmpty().ifBlank { selectedPoint.label }
          val detailLine =
            if (selectedEntry != null && (selectedEntry.plannedSeconds > 0 || selectedEntry.actualSeconds > 0)) {
              context.getString(
                R.string.history_planned_actual_format,
                formatCompactDuration(selectedEntry.plannedSeconds),
                formatCompactDuration(selectedEntry.actualSeconds),
              )
            } else {
              ""
            }
          Surface(
            shape = RoundedCornerShape(PanelRadius.control),
            color = toneColor.copy(alpha = 0.12f),
            modifier = Modifier.fillMaxWidth().testTag("history_trend_detail"),
          ) {
            Row(
              Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  text = label,
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.SemiBold,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                if (detailLine.isNotEmpty()) {
                  Text(
                    text = detailLine,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                  )
                }
              }
              Text(
                text = formatSignedDelta(selectedPoint.deltaSeconds),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = toneColor,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
internal fun HistorySummaryHero(summary: MeetingHistoryAggregate) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val toneColor = pacingToneColor(summary.averageTone, ext.online, ext.tealAccent, ext.wine, ext.muted)
  val avgLabel =
    when (summary.averageTone) {
      PacingTone.UNKNOWN -> context.str(R.string.history_tone_unknown)
      PacingTone.ON_TRACK -> context.str(R.string.history_tone_on_track)
      PacingTone.AHEAD -> context.str(R.string.history_tone_ahead)
      PacingTone.BEHIND -> context.str(R.string.history_tone_behind)
    }

  Surface(
    shape = RoundedCornerShape(PanelRadius.card),
    color = ext.surfaceSoft,
    border = BorderStroke(1.dp, ext.hairline),
    modifier = Modifier.fillMaxWidth().testTag("history_summary_card"),
  ) {
    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(
        text = context.str(R.string.history_summary_header).uppercase(),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        color = ext.tealAccent,
      )
      Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text =
              if (summary.measuredMeetings > 0) formatSignedDelta(summary.averageDeltaSeconds)
              else "—",
            style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold,
            color = toneColor,
          )
          Text(
            text = "$avgLabel · ${context.getString(R.string.history_count_format, summary.totalMeetings)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          MiniStatPill(context.str(R.string.history_tone_ahead), summary.aheadCount, ext.tealAccent)
          MiniStatPill(context.str(R.string.history_tone_on_track), summary.onTrackCount, ext.online)
          MiniStatPill(context.str(R.string.history_tone_behind), summary.behindCount, ext.wine)
        }
      }
    }
  }
}

@Composable
internal fun MiniStatPill(label: String, count: Int, tint: Color) {
  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(
      text = count.toString(),
      style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
      fontWeight = FontWeight.Bold,
      color = tint,
    )
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
    )
  }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun HistoryEntryCard(
  entry: MeetingHistoryEntry,
  toleranceSeconds: Int,
  expanded: Boolean,
  onToggleExpand: () -> Unit,
  onRequestDeleteLocal: (() -> Unit)?,
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val cardContent: @Composable () -> Unit = {
    val delta = remember(entry, toleranceSeconds) {
      computePacingDelta(entry.plannedSeconds, entry.actualSeconds, toleranceSeconds)
    }
    val toneColor = pacingToneColor(delta.tone, ext.online, ext.tealAccent, ext.wine, ext.muted)
    val toneLabel =
      when (delta.tone) {
        PacingTone.ON_TRACK -> context.str(R.string.history_tone_on_track)
        PacingTone.AHEAD -> context.str(R.string.history_tone_ahead)
        PacingTone.BEHIND -> context.str(R.string.history_tone_behind)
        PacingTone.UNKNOWN -> context.str(R.string.history_tone_unknown)
      }
    val title = entry.dateRange.ifBlank { entry.date }.ifBlank { "—" }
    val meta =
      listOf(
        entry.profileName,
        context.str(if (entry.source == HistorySource.LOCAL) R.string.history_source_local else R.string.history_source_server),
        entry.date.takeIf { it.isNotBlank() && it != title }.orEmpty(),
        context.getString(R.string.history_parts_format, entry.completedCount, entry.totalCount),
      ).filter { it.isNotBlank() }.joinToString(" · ")
    val entryCd =
      context.getString(
        R.string.history_entry_cd,
        title,
        toneLabel,
        if (delta.tone != PacingTone.UNKNOWN) formatSignedDelta(delta.deltaSeconds) else "",
      )

    Surface(
      shape = RoundedCornerShape(PanelRadius.card),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, ext.hairline),
      modifier = Modifier.fillMaxWidth().testTag("history_entry_${entry.id}"),
    ) {
      Column {
        Row(
          Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onToggleExpand)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) { contentDescription = entryCd; stateDescription = if (expanded) "expanded" else "collapsed" },
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = title,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = meta,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (entry.plannedSeconds > 0 || entry.actualSeconds > 0) {
              Text(
                text =
                  context.getString(
                    R.string.history_planned_actual_format,
                    formatCompactDuration(entry.plannedSeconds),
                    formatCompactDuration(entry.actualSeconds),
                  ),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = ext.muted,
              )
            }
          }
          Surface(
            shape = RoundedCornerShape(999.dp),
            color = toneColor.copy(alpha = 0.14f),
          ) {
            Text(
              text =
                if (delta.tone != PacingTone.UNKNOWN) "$toneLabel ${formatSignedDelta(delta.deltaSeconds)}"
                else toneLabel,
              style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
              fontWeight = FontWeight.Bold,
              color = toneColor,
              maxLines = 1,
              modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            )
          }
          Icon(
            if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = null,
            tint = ext.muted,
          )
        }

        AnimatedVisibility(visible = expanded, enter = expandVertically(tween(PanelMotion.STANDARD_MS, easing = PanelMotion.ease)) + fadeIn(tween(PanelMotion.QUICK_MS, easing = PanelMotion.ease)), exit = shrinkVertically(tween(PanelMotion.EXIT_MS, easing = PanelMotion.easeExit)) + fadeOut(tween(PanelMotion.QUICK_MS, easing = PanelMotion.easeExit))) {
          Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(color = ext.hairline)
            if (entry.items.isEmpty()) {
              Text(
                text = context.str(R.string.history_no_items),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(14.dp),
              )
            } else {
              Column(
                Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                entry.items.forEach { item ->
                  val itemDelta = computePacingDelta(item.plannedSeconds, item.actualSeconds, toleranceSeconds)
                  val itemColor = pacingToneColor(itemDelta.tone, ext.online, ext.tealAccent, ext.wine, ext.muted)
                  Row(
                    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                      contentDescription =
                        "${item.title}, ${formatCompactDuration(item.plannedSeconds)} / ${formatCompactDuration(item.actualSeconds)}"
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    Box(
                      Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (item.completed) itemColor else ext.hairline)
                    )
                    Text(
                      text = item.title.ifBlank { "—" },
                      style = MaterialTheme.typography.bodySmall,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.weight(1f),
                    )
                    Text(
                      text =
                        "${formatCompactDuration(item.plannedSeconds)} / ${formatCompactDuration(item.actualSeconds)}",
                      style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                      color = itemColor,
                      maxLines = 1,
                    )
                  }
                }
              }
            }
            if (onRequestDeleteLocal != null) {
              Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.End,
              ) {
                TextButton(
                  onClick = onRequestDeleteLocal,
                  modifier = Modifier.heightIn(min = 48.dp).testTag("history_delete_local_${entry.id}"),
                ) {
                  Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp), tint = ext.wine)
                  Text(
                    text = context.str(R.string.history_delete_local_entry),
                    color = ext.wine,
                    modifier = Modifier.padding(start = 4.dp),
                  )
                }
              }
            }
          }
        }
      }
    }
  }

  // Deslizar para remover APENAS cópias locais, e SEMPRE pedindo confirmação
  // explícita (snap-back imediato, nunca apaga sozinho no gesto).
  if (onRequestDeleteLocal == null) {
    cardContent()
  } else {
    val dismissState = rememberSwipeToDismissBoxState()
    LaunchedEffect(dismissState.currentValue) {
      if (dismissState.currentValue == SwipeToDismissBoxValue.EndToStart) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        onRequestDeleteLocal()
        // Volta o card imediatamente até o usuário confirmar no diálogo.
        dismissState.snapTo(SwipeToDismissBoxValue.Settled)
      }
    }
    SwipeToDismissBox(
      state = dismissState,
      enableDismissFromStartToEnd = false,
      enableDismissFromEndToStart = true,
      backgroundContent = {
        Box(
          Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(PanelRadius.card))
            .background(ext.wine.copy(alpha = 0.14f))
            .padding(horizontal = 18.dp),
          contentAlignment = Alignment.CenterEnd,
        ) {
          Icon(
            Icons.Rounded.DeleteOutline,
            contentDescription = context.str(R.string.history_delete_local_entry),
            tint = ext.wine,
          )
        }
      },
      content = { cardContent() },
    )
  }
}

@Composable
internal fun TopBehindPartsCard(insights: List<BehindPartInsight>) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  Surface(
    shape = RoundedCornerShape(PanelRadius.card),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth().testTag("history_top_behind_card"),
  ) {
    Column(
      Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
          Icons.Rounded.Schedule,
          contentDescription = null,
          tint = ext.wine,
          modifier = Modifier.size(16.dp),
        )
        Text(
          text = context.str(R.string.history_top_behind_title),
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      insights.forEachIndexed { idx, insight ->
        if (idx > 0) {
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        }
        Row(
          Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = insight.title,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          Text(
            text =
              context.getString(
                R.string.history_top_behind_sub,
                insight.occurrences,
                formatSignedDelta(insight.avgOverSeconds),
              ),
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = ext.wine,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
          )
        }
      }
    }
  }
}

internal fun pacingToneColor(
  tone: PacingTone,
  online: Color,
  teal: Color,
  wine: Color,
  muted: Color,
): Color =
  when (tone) {
    PacingTone.ON_TRACK -> online
    PacingTone.AHEAD -> teal
    PacingTone.BEHIND -> wine
    PacingTone.UNKNOWN -> muted
  }
