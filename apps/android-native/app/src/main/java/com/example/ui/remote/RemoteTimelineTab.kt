package com.example.ui.remote

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.PacingKind
import com.example.core.RemoteState
import com.example.core.closingCommentsUnlocked
import com.example.core.displaySongs
import com.example.core.RemoteTimelineSegment
import com.example.core.pacingInfo
import com.example.core.pendingAutomation
import com.example.core.timelinePreselectedId
import com.example.ui.LocalizedSheetContent
import com.example.ui.pacingTexts
import com.example.ui.shell.glassBorder
import com.example.ui.str
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.PanelRadius
import com.example.ui.theme.bestOnColor
import com.example.ui.theme.ensureContrast
import kotlinx.coroutines.delay
import org.json.JSONObject

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TimelineTab(
  s: RemoteState,
  clock: LiveClock = LiveClock(),
  canOperate: Boolean,
  isTablet: Boolean = false,
  onOpenWeek: () -> Unit = {},
  pendingPosts: Int = 0,
  bottomPadding: Dp = 16.dp,
  topPadding: Dp = 8.dp,
  calendarJson: JSONObject? = null,
  scheduledZeroAtMs: Long = 0L,
  onSchedule: (Long) -> Unit = {},
  post: Poster,
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val tl = s.timeline
  var confirm by remember { mutableStateOf<RemoteTimelineSegment?>(null) }
  // Pré-seleção local (comentários/cântico não têm campo no servidor):
  // um só tracejado, igual ao painel; some quando o bloco vira ativo.
  var localPickId by remember { mutableStateOf("") }
  val preselectedId = timelinePreselectedId(s, localPickId)
  LaunchedEffect(tl.activeItemId, tl.sessionId, tl.phase) {
    if (localPickId == tl.activeItemId || tl.phase == "idle") localPickId = ""
  }
  var resetArmed by remember { mutableStateOf(false) }
  LaunchedEffect(resetArmed) {
    if (resetArmed) {
      delay(4000)
      resetArmed = false
    }
  }
  // Mesmo relógio único do card/No ar (antes: delay(1000) próprio com
  // deriva e fase diferente do timer da parte/comentários).
  val pendingAuto = pendingAutomation(s, context.pacingTexts())

  val summaryBlock: @Composable () -> Unit = {
    // Fatia ritmo: tick lido só aqui, não no corpo da aba (lista não
    // recompõe 4×/s com o relógio).
    val paceExtra = clock.segmentExtraSeconds(tl.segmentElapsedSeconds)
    val pacing = pacingInfo(s, paceExtra, context.pacingTexts())
    SectionTitle(context.str(R.string.timeline_title, phaseLabel(context, tl.phase)))
    if (pacing != null) {
      Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        val (bg, rawFg, icon) =
          when (pacing.kind) {
            PacingKind.ON_TIME, PacingKind.EARLY ->
              Triple(
                MaterialTheme.colorScheme.primaryContainer,
                MaterialTheme.colorScheme.onPrimaryContainer,
                Icons.Rounded.CheckCircle,
              )
            PacingKind.ATTENTION ->
              Triple(
                MaterialTheme.colorScheme.secondaryContainer,
                MaterialTheme.colorScheme.onSecondaryContainer,
                Icons.Rounded.WarningAmber,
              )
            PacingKind.CRITICAL ->
              Triple(ext.wineSoft, ext.wine, Icons.Rounded.ErrorOutline)
            else ->
              Triple(
                MaterialTheme.colorScheme.surfaceVariant,
                MaterialTheme.colorScheme.onSurfaceVariant,
                Icons.Rounded.Schedule,
              )
          }
        val fg = ensureContrast(rawFg, bg, 4.5f)
        Surface(
          shape = RoundedCornerShape(PanelRadius.pill),
          color = bg,
          contentColor = fg,
          border = BorderStroke(1.dp, fg.copy(alpha = 0.65f)),
        ) {
          Row(
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
            Text(
              pacing.text,
              color = fg,
              fontWeight = FontWeight.Bold,
              fontSize = 13.sp,
              style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            )
          }
        }
        Spacer(Modifier.weight(1f))
        if (canOperate && tl.sessionId.isNotBlank() && tl.phase != "idle") {
          OutlinedButton(
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              if (!resetArmed) resetArmed = true
              else {
                resetArmed = false
                post(
                  "/api/action",
                  JSONObject().put("action", "timelineReset"),
                  context.str(R.string.pacing_reset_done),
                )
              }
            },
            shape = RoundedCornerShape(PanelRadius.button),
            colors = ButtonDefaults.outlinedButtonColors(
              containerColor = if (resetArmed) ext.wineSoft else Color.Transparent,
              contentColor = if (resetArmed) ext.wine else MaterialTheme.colorScheme.onSurface,
            ),
            modifier = Modifier.heightIn(min = 48.dp),
          ) {
            Text(
              stringResource(
                if (resetArmed) R.string.pacing_reset_confirm else R.string.pacing_reset
              )
            )
          }
        }
      }
    }
    if (pendingAuto != null) {
      Surface(
        shape = RoundedCornerShape(PanelRadius.card),
        color = ext.wineSoft,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, ext.wine.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            Icons.Rounded.WarningAmber,
            contentDescription = null,
            tint = ext.wine,
            modifier = Modifier.size(18.dp),
          )
          Spacer(Modifier.width(8.dp))
          Text(
            pendingAuto.label,
            Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyMedium,
          )
          if (canOperate) {
            TextButton(
              onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                post(
                  "/api/action",
                  JSONObject().putAll("action" to "cancelPendingAutomation", "kind" to pendingAuto.kind),
                  context.str(R.string.pending_cancelled),
                )
              },
              colors = ButtonDefaults.textButtonColors(contentColor = ext.wine),
              modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.pending_cancel)) }
          }
        }
      }
    }
    if (canOperate) {
      GuidedActionButton(
        s = s,
        clock = clock,
        pendingPosts = pendingPosts,
        calendarJson = calendarJson,
        scheduledZeroAtMs = scheduledZeroAtMs,
        onSchedule = onSchedule,
        onOpenWeek = onOpenWeek,
        post = post,
      )
      NextCueButton(s, pendingPosts, post)
    }
  }

  val segmentCard: @Composable (RemoteTimelineSegment) -> Unit = { seg ->
    val active = seg.id == tl.activeItemId
    val expected = seg.id == preselectedId && !active
    val counting = active && (tl.phase == "running" || tl.phase == "media")
    val done = seg.id in tl.completedItemIds
    // Finais travados até o estudo contar/concluir (gate do servidor).
    val closingLocked = seg.id == "closing-comments" && !closingCommentsUnlocked(tl)
    val bg by
      animateColorAsState(
        when {
          active -> MaterialTheme.colorScheme.primaryContainer
          done -> MaterialTheme.colorScheme.surfaceVariant
          else -> MaterialTheme.colorScheme.surface
        },
        tween(STANDARD, easing = Ease),
        label = "seg",
      )
    val fg =
      when {
        active -> bestOnColor(bg)
        done -> ensureContrast(MaterialTheme.colorScheme.onSurfaceVariant, bg, 4.5f)
        else -> MaterialTheme.colorScheme.onSurface
      }
    val subFg = ensureContrast(MaterialTheme.colorScheme.onSurfaceVariant, bg, 4.5f)
    val a11yState =
      when {
        counting -> context.str(R.string.timeline_counting)
        active && tl.phase == "paused" -> context.str(R.string.timeline_paused)
        active -> context.str(R.string.timeline_prepared)
        done -> context.str(R.string.a11y_state_done)
        closingLocked -> context.str(R.string.closing_locked)
        expected -> context.str(R.string.a11y_state_selected)
        else -> null
      }
    Card(
      shape = RoundedCornerShape(PanelRadius.card),
      colors = CardDefaults.cardColors(containerColor = bg, contentColor = fg),
      border =
        when {
          active -> BorderStroke(1.5.dp, ext.tealAccent)
          expected -> BorderStroke(1.5.dp, ext.tealAccent.copy(alpha = 0.7f))
          else -> glassBorder()
        },
      modifier =
        Modifier.fillMaxWidth()
          .semantics {
            role = Role.Button
            selected = expected
            if (a11yState != null) stateDescription = a11yState
          }
          .combinedClickable(
            enabled = canOperate && !seg.disabled,
            onClickLabel = context.str(R.string.timeline_select_cd),
            onLongClickLabel =
              context.str(
                when {
                  closingLocked -> R.string.common_details
                  seg.kind == "opening" || seg.kind == "closing" ->
                    R.string.timeline_start_timer_cd
                  else -> R.string.timeline_air_cd
                }
              ),
            onClick = {
              // Toque só seleciona (painel/remote): nunca põe no ar nem
              // inicia timer de comentários. Timer: 1º toque mostra.
              if (!canOperate || seg.disabled) return@combinedClickable
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              localPickId = seg.id
              when (seg.kind) {
                "part" ->
                  post(
                    "/api/action",
                    JSONObject().putAll("action" to "select", "partId" to seg.partId),
                    null,
                  )
                "timer" ->
                  if (!(s.overlay.visible && s.overlay.mode == "timer")) {
                    post("/api/action", sceneBody("timer"), context.str(R.string.notice_timer_on_air))
                  }
                else -> Unit // song/opening/closing: só pré-seleciona
              }
            },
            onLongClick = {
              if (canOperate && !seg.disabled && seg.kind in setOf("part", "song", "opening", "closing", "timer")) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                confirm = seg
              }
            },
          ),
    ) {
      Row(
        Modifier.height(IntrinsicSize.Min).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          Modifier.width(5.dp).fillMaxHeight()
            .background(
              if (done) sectionColor(seg.sectionKey, ext).copy(alpha = 0.35f)
              else sectionColor(seg.sectionKey, ext)
            )
        )
        Column(Modifier.weight(1f).padding(16.dp)) {
          Text(
            seg.title.ifBlank { seg.id },
            color = fg,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            listOfNotNull(
              if (seg.durationKnown) fmt(seg.durationSeconds) else null,
              if (closingLocked) context.str(R.string.guided_after_bible_study) else null,
              when {
                counting -> context.str(R.string.timeline_counting)
                active && tl.phase == "paused" -> context.str(R.string.timeline_paused)
                active -> context.str(R.string.timeline_prepared)
                else -> null
              },
              if (expected) context.str(R.string.timeline_preselected) else null,
              if (done) context.str(R.string.timeline_done) else null,
              if (seg.disabled) context.str(R.string.timeline_disabled_settings) else null,
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = subFg,
          )
          val maxDur = tl.schedule.maxOfOrNull { it.durationSeconds } ?: 0
          if (seg.durationKnown && maxDur > 0) {
            Spacer(Modifier.height(6.dp))
            Box(
              Modifier.fillMaxWidth((seg.durationSeconds.toFloat() / maxDur).coerceIn(0.04f, 1f))
                .height(4.dp)
                .background(
                  if (done) sectionColor(seg.sectionKey, ext).copy(alpha = 0.35f)
                  else sectionColor(seg.sectionKey, ext),
                  RoundedCornerShape(PanelRadius.pill),
                )
            )
          }
        }
        if (closingLocked) {
          Icon(
            Icons.Rounded.Lock,
            contentDescription = null,
            tint = subFg,
            modifier = Modifier.padding(end = 16.dp).size(20.dp),
          )
        } else if (active) {
          Icon(
            Icons.Rounded.Check,
            contentDescription = a11yState,
            tint = ensureContrast(ext.tealAccent, bg, 3.0f),
            modifier = Modifier.padding(end = 16.dp),
          )
        }
      }
    }
  }

  if (tl.schedule.isEmpty()) {
    Box(
      Modifier.fillMaxSize().padding(horizontal = 16.dp),
      contentAlignment = Alignment.Center,
    ) {
      EmptyStateCard(
        icon = Icons.Rounded.Schedule,
        title = context.str(R.string.empty_timeline_title),
        body = context.str(R.string.empty_timeline_body),
        actionLabel = context.str(R.string.empty_parts_cta),
        onAction = onOpenWeek,
        modifier = Modifier.testTag("empty_timeline_card"),
      )
    }
  } else if (isTablet) {
    Row(
      Modifier.fillMaxSize().padding(horizontal = 16.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      LazyColumn(
        Modifier.weight(1f).fillMaxHeight(),
        contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(tl.schedule, key = { it.id }, contentType = { "segment" }) { seg -> segmentCard(seg) }
      }
      Column(
        Modifier.width(340.dp).fillMaxHeight()
          .verticalScroll(rememberScrollState())
          .padding(top = topPadding, bottom = bottomPadding)
          .testTag("timeline_summary_pane"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        summaryBlock()
      }
    }
  } else {
    LazyColumn(
      Modifier.fillMaxSize().padding(horizontal = 16.dp),
      contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      item {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          summaryBlock()
        }
      }
      items(tl.schedule, key = { it.id }, contentType = { "segment" }) { seg -> segmentCard(seg) }
    }
  }
  confirm?.let { seg ->
    AlertDialog(
      onDismissRequest = { confirm = null },
      title = {
        LocalizedSheetContent(context) {
        Text(
          context.str(
            if (seg.kind == "opening" || seg.kind == "closing")
              R.string.timeline_start_comments_q
            else R.string.timeline_put_on_air_q
          )
        )
        }
      },
      text = {
        LocalizedSheetContent(context) {
        Text(
          if (seg.id == "closing-comments" && !closingCommentsUnlocked(s.timeline))
            seg.title.ifBlank { seg.id } + "\n\n" + context.str(R.string.closing_locked)
          else seg.title.ifBlank { seg.id }
        )
        }
      },
      confirmButton = {
        LocalizedSheetContent(context) {
        if (seg.id != "closing-comments" || closingCommentsUnlocked(s.timeline))
        TextButton(
          onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            when (seg.kind) {
              "part" -> post("/api/action", sceneBody("part", seg.partId), context.str(R.string.part_on_air_plain))
              "opening" ->
                post(
                  "/api/action",
                  JSONObject().put("action", "timelineOpeningStart"),
                  context.str(R.string.notice_opening_comments),
                )
              "closing" ->
                post(
                  "/api/action",
                  JSONObject().put("action", "timelineClosingStart"),
                  context.str(R.string.notice_closing_comments),
                )
              "timer" -> post("/api/action", sceneBody("timer"), context.str(R.string.notice_timer_on_air))
              "song" -> {
                val song =
                  displaySongs(s)
                    .firstOrNull { it.number == seg.number && it.occurrence == seg.occurrence }
                    ?: displaySongs(s).firstOrNull { it.number == seg.number }
                if (song != null) {
                  post(
                    "/api/video",
                    JSONObject().putAll(
                      "action" to "play",
                      "id" to song.id,
                      "sourceId" to song.sourceId.ifBlank { song.id },
                      "url" to song.url.ifBlank { song.videoUrl },
                      "title" to song.title,
                      "poster" to song.poster,
                      "duration" to song.durationSeconds,
                      "sectionKey" to "song",
                    ),
                    song.title,
                  )
                }
              }
              else -> Unit
            }
            confirm = null
          }
        ) {
          Text(
            context.str(
              if (seg.kind == "opening" || seg.kind == "closing")
                R.string.timeline_start_timer_cd
              else R.string.timeline_put_on_air
            )
          )
        }
        }
      },
      dismissButton = {
        LocalizedSheetContent(context) {
        TextButton(onClick = { confirm = null }) { Text(context.str(R.string.common_cancel)) }
        }
      },
    )
  }
}
