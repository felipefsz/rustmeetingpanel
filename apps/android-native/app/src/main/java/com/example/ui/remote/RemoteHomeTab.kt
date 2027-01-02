package com.example.ui.remote

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.RemoteState
import com.example.core.customTimerSeconds
import com.example.core.meetingIsWeekend
import com.example.core.meetingTimeToday
import com.example.core.stopwatchSeconds
import com.example.core.timerRemainingSeconds
import com.example.core.refreshCurrentBody
import com.example.core.timerModeCapabilities
import com.example.core.timerOvertimeSeconds
import com.example.ui.LocalizedSheetContent
import com.example.ui.OpeningSongRow
import com.example.ui.str
import com.example.ui.shell.glassBorder
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.LifeWine
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.PanelRadius
import com.example.ui.theme.bestOnColor
import java.util.Calendar
import kotlinx.coroutines.delay
import org.json.JSONObject

/**
 * Aba Início refinada:
 * - Botões rápidos usam bestOnColor() em vez de Color.White fixo (WCAG AA garantido).
 * - TimerCard usa numerais tabulares (`tnum`), âncora monotônica (`elapsedRealtime()`),
 *   capacidades por modo (Relógio / Cronômetro / Temporizador) e confirmação ao zerar.
 * - Faixa enxuta de Lower Thirds (com folha de configuração completa) e acesso ao Gerenciador de QR.
 */
@Composable
internal fun HomeTab(
  s: RemoteState,
  clock: LiveClock = LiveClock(),
  canOperate: Boolean,
  post: Poster,
  onOpenWeek: () -> Unit,
  onOpenSong: () -> Unit,
  calendarJson: JSONObject? = null,
  scheduledZeroAtMs: Long = 0L,
  onSchedule: (Long) -> Unit = {},
  onNotice: (String) -> Unit = {},
  onOpenLowerSheet: () -> Unit = {},
  onOpenQrManager: () -> Unit = {},
  onOpenSpeakerTimer: () -> Unit = {},
  pendingPosts: Int = 0,
  // /api/refresh em voo: ícone vira spinner e o botão trava.
  refreshBusy: Boolean = false,
  isTablet: Boolean = false,
  bottomPadding: androidx.compose.ui.unit.Dp = 16.dp,
  topPadding: androidx.compose.ui.unit.Dp = 8.dp,
  goTab: (NativeTab) -> Unit,
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val ov = s.overlay

  val weekBlock: @Composable () -> Unit = {
    androidx.compose.material3.Surface(
      shape = RoundedCornerShape(PanelRadius.card),
      color = MaterialTheme.colorScheme.surface,
      border = glassBorder(),
      shadowElevation = 1.dp,
      modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
    ) {
      Column {
        Box(Modifier.fillMaxWidth().height(3.dp).background(ext.monthLine))
        Row(
          Modifier.fillMaxWidth().padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          TextButton(
            onClick = onOpenWeek,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("home_week_button"),
          ) {
            Row(
              Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                s.meeting?.label?.ifBlank { context.str(R.string.guided_choose_week) }
                  ?: context.str(R.string.guided_choose_week),
                style = MaterialTheme.typography.titleMedium,
                color = ext.monthTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
              )
              Spacer(Modifier.width(4.dp))
              Icon(
                Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = ext.tealAccent,
              )
            }
          }
          androidx.compose.material3.IconButton(
            onClick = {
              // Busy: botão segue focável/legível (spinner + CD),
              // mas o toque não dispara um 2º /api/refresh.
              if (refreshBusy) return@IconButton
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              post("/api/refresh", refreshCurrentBody(s), context.str(R.string.home_program_updated))
            },
            enabled = canOperate,
            modifier = Modifier
              .semantics {
                contentDescription = context.str(
                  if (refreshBusy) R.string.refresh_in_progress
                  else R.string.home_refresh_cd
                )
                if (refreshBusy) {
                  stateDescription = context.str(R.string.refresh_in_progress)
                }
              }
              .testTag("home_refresh_button"),
          ) {
            if (refreshBusy) {
              CircularProgressIndicator(
                Modifier.size(22.dp).clearAndSetSemantics {},
                color = ext.tealAccent,
                strokeWidth = 2.dp,
              )
            } else {
              Icon(
                Icons.Rounded.Refresh,
                // CD mora no botão (único nó focável/legível).
                contentDescription = null,
                tint = if (canOperate) ext.tealAccent else ext.muted,
              )
            }
          }
        }
      }
    }
  }
  val guidedBlock: @Composable () -> Unit = {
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
  }
  val nextCueBlock: @Composable () -> Unit = {
    NextCueButton(s, pendingPosts, post)
  }
  val quickActionsBlock: @Composable () -> Unit = {
    CollapsibleCategory(
      title = context.str(R.string.home_quick_actions),
      testTag = "home_quick_actions_category",
    ) {
      val coverMode = ov.coverDisplay.ifBlank { s.settings.coverDisplayMode }
      val timerActive = ov.visible && ov.mode == "timer"
      val qrActive = ov.visible && ov.mode == "qr"
      val hideActive = !ov.visible
      // 320dp ou fonte grande: 2 colunas (3 quebrava "Temporiz/ador"
      // e "Ocult/ar" nos prints da matriz bloco 16).
      BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns =
          if (maxWidth < 360.dp || LocalDensity.current.fontScale > 1.3f) 2 else 3
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
          maxItemsInEachRow = columns,
        ) {
          listOf(
            Triple("cover-yeartext", context.str(R.string.home_cover_yeartext_short), Icons.Rounded.AutoStories),
            Triple("cover", context.str(R.string.home_cover), Icons.Rounded.Image),
            Triple("yeartext", context.str(R.string.home_yeartext), Icons.Rounded.FormatQuote),
          ).forEach { (mode, label, icon) ->
            SceneTileButton(
              label = label,
              icon = icon,
              accent = ext.treasures,
              activeFill = MaterialTheme.colorScheme.primary,
              active = ov.visible && ov.mode == "cover" && coverMode == mode,
              onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (ov.visible && ov.mode == "cover" && coverMode == mode) {
                  post("/api/action", sceneBody("hide"), context.str(R.string.notice_hidden))
                } else {
                  post("/api/action", sceneBody("cover", coverDisplay = mode), label)
                }
              },
              modifier = Modifier.weight(1f),
            )
          }
          SceneTileButton(
            label = when (s.timer.displayMode) {
              "stopwatch" -> context.str(R.string.timer_stopwatch)
              "clock" -> context.str(R.string.timer_clock)
              else -> context.str(R.string.home_timer)
            },
            icon = Icons.Rounded.Timer,
            accent = ext.wine,
            activeFill = LifeWine,
            active = timerActive,
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              post("/api/action", sceneBody("timer"), context.str(R.string.notice_timer_on_air))
            },
            modifier = Modifier.weight(1f),
          )
          SceneTileButton(
            label = context.str(R.string.home_qr),
            accent = ext.monthLine,
            activeFill = MaterialTheme.colorScheme.onSurface,
            active = qrActive,
            icon = Icons.Rounded.QrCode2,
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              if (qrActive) {
                post("/api/action", sceneBody("hide"), context.str(R.string.notice_hidden))
              } else if (!ov.resource.hasUrl) {
                onOpenQrManager()
              } else {
                post("/api/action", sceneBody("qr"), context.str(R.string.notice_qr_on_air))
              }
            },
            onLongClick = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              onOpenQrManager()
            },
            modifier = Modifier.weight(1f).testTag("home_qr_button"),
          )
          SceneTileButton(
            label = context.str(R.string.home_hide),
            icon = Icons.Rounded.VisibilityOff,
            accent = ext.muted,
            active = hideActive,
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              post("/api/action", sceneBody("hide"), context.str(R.string.notice_hidden))
            },
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
  val viewOnlyBlock: @Composable () -> Unit = {
    Card(
      shape = RoundedCornerShape(PanelRadius.card),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      border = BorderStroke(1.dp, ext.hairline),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Text(context.str(R.string.home_view_only_hint), Modifier.padding(16.dp))
    }
  }
  val timerBlock: @Composable () -> Unit = {
    CollapsibleCategory(
      title = context.str(R.string.home_timer_card),
      testTag = "home_timer_category",
    ) {
      TimerCard(s, canOperate, post, calendarJson, scheduledZeroAtMs, onSchedule, clock, onOpenSpeakerTimer)
    }
  }
  val lowerBlock: @Composable () -> Unit = {
    CollapsibleCategory(
      title = context.str(R.string.lt_section),
      testTag = "home_lower_category",
    ) {
      QuickLowerThirdStrip(s, canOperate, post, onOpenSheet = onOpenLowerSheet, onNotice = onNotice)
    }
  }
  val timelineButtonBlock: @Composable () -> Unit = {
    OutlinedButton(
      onClick = { goTab(NativeTab.TIMELINE) },
      shape = RoundedCornerShape(PanelRadius.button),
      modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) { Text(context.str(R.string.home_view_timeline)) }
  }
  // Master-detail no tablet (bloco 29), como Mídias/Partes/Timeline:
  // esquerda flexível com o fluxo da reunião (semana, agora, próxima,
  // cenas), direita fixa com as ferramentas que ficam à vista
  // (temporizador + lower thirds), cada painel com rolagem própria.
  // Largura do detalhe nos valores das abas irmãs: 400 (Mídias) em
  // tablet largo, 380 (Partes), 340 (Timeline) no estreito/retrato —
  // esquerda nunca espremida abaixo do utilizável.
  val singleList: @Composable () -> Unit = {
    LazyColumn(
      Modifier.fillMaxSize().padding(horizontal = 16.dp).testTag("home_list"),
      contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item(key = "k1", contentType = "k1") { weekBlock() }
      if (meetingIsWeekend(s)) {
        item(key = "k2", contentType = "k2") { OpeningSongRow(s, onOpenSong) }
      }
      if (canOperate) {
        item(key = "k3", contentType = "k3") { guidedBlock() }
        item(key = "k4", contentType = "k4") { nextCueBlock() }
        item(key = "k5", contentType = "k5") { quickActionsBlock() }
      } else {
        item(key = "k6", contentType = "k6") { viewOnlyBlock() }
      }
      item(key = "k7", contentType = "k7") { timerBlock() }
      item(key = "k8", contentType = "k8") { lowerBlock() }
      item(key = "k9", contentType = "k9") { timelineButtonBlock() }
    }
  }
  if (isTablet) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
      // Tablet estreito/janela dividida (conteúdo < 660dp, já sem o
      // rail): detalhe fixo de 340 espremeria o master p/ < 280dp —
      // lista única, como no celular (crítico bloco 29).
      if (maxWidth < 660.dp) {
        singleList()
        return@BoxWithConstraints
      }
      val detailWidth = when {
        maxWidth >= 1100.dp -> 400.dp
        maxWidth >= 900.dp -> 380.dp
        else -> 340.dp
      }
      Row(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        LazyColumn(
          Modifier.weight(1f).fillMaxHeight().testTag("home_master_pane"),
          contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          item(key = "k1", contentType = "k1") { weekBlock() }
          if (meetingIsWeekend(s)) {
            item(key = "k2", contentType = "k2") { OpeningSongRow(s, onOpenSong) }
          }
          if (canOperate) {
            item(key = "k3", contentType = "k3") { guidedBlock() }
            item(key = "k4", contentType = "k4") { nextCueBlock() }
            item(key = "k5", contentType = "k5") { quickActionsBlock() }
          } else {
            item(key = "k6", contentType = "k6") { viewOnlyBlock() }
          }
          item(key = "k9", contentType = "k9") { timelineButtonBlock() }
        }
        LazyColumn(
          Modifier.width(detailWidth).fillMaxHeight().testTag("home_detail_pane"),
          contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          item(key = "k7", contentType = "k7") { timerBlock() }
          item(key = "k8", contentType = "k8") { lowerBlock() }
        }
      }
    }
    return
  }

  singleList()
}

@Composable
internal fun TimerCard(
  s: RemoteState,
  canOperate: Boolean,
  post: Poster,
  calendarJson: JSONObject? = null,
  scheduledZeroAtMs: Long = 0L,
  onSchedule: (Long) -> Unit = {},
  clock: LiveClock = LiveClock(),
  onOpenSpeakerTimer: () -> Unit = {},
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val t = s.timer
  var confirmReset by remember { mutableStateOf(false) }
  // Fatia timer/progresso: só a folha TimerReadoutSlice lê o tick
  // (4×/s); controles/presets do card não recompõem com o relógio.
  val caps = remember(t.displayMode) { timerModeCapabilities(t.displayMode) }
  Card(
    shape = RoundedCornerShape(PanelRadius.card),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = glassBorder(),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    modifier = Modifier.fillMaxWidth().testTag("timer_card"),
  ) {
    Column(Modifier.fillMaxWidth()) {
      Box(
        Modifier
          .fillMaxWidth()
          .height(2.5.dp)
          .background(ext.treasures)
      )
      Column(
        Modifier.fillMaxWidth().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
      Text(
        when {
          caps.isClock -> context.str(R.string.timer_eyebrow_clock)
          caps.isStopwatch -> context.str(R.string.timer_eyebrow_stopwatch)
          else -> context.str(R.string.timer_eyebrow_timer)
        },
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.Bold,
      )
      TimerReadoutSlice(s, clock, caps)
      // Modo só-temporizador (bloco 39): leitura em tela cheia,
      // vale também só-ver; transporte lá dentro segue o papel.
      OutlinedButton(
        onClick = onOpenSpeakerTimer,
        shape = RoundedCornerShape(PanelRadius.button),
        modifier =
          Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("speaker_timer_open_button"),
      ) {
        Icon(Icons.Rounded.Timer, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(
          context.str(R.string.search_action_speaker_timer),
          fontWeight = FontWeight.Bold,
          maxLines = 2,
          textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
      }

      if (canOperate) {
        val timerOnAir = s.overlay.visible && s.overlay.mode == "timer"
        OutlinedButton(
          onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            if (timerOnAir) post("/api/action", sceneBody("hide"), context.str(R.string.notice_hidden))
            else post("/api/action", sceneBody("timer"), context.str(R.string.notice_timer_on_air))
          },
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("timer_show_button"),
        ) {
          Icon(if (timerOnAir) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null)
          Spacer(Modifier.width(8.dp))
          Text(
            context.str(if (timerOnAir) R.string.home_hide else R.string.media_show_obs),
            fontWeight = FontWeight.Bold,
          )
        }
        if (caps.showTransport) {
          // Ação primária destacada na largura toda p/ fácil alcance em pé.
          Button(
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              post("/api/timer", JSONObject().put("action", if (t.isRunning) "pause" else "start"), null)
            },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("timer_toggle_button"),
          ) {
            Icon(if (t.isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null)
            Spacer(Modifier.width(8.dp))
            Text(
              stringResource(if (t.isRunning) R.string.timer_pause else R.string.timer_start),
              fontWeight = FontWeight.Bold,
            )
          }
          // Controles secundários com alvos generosos (sem aperto em 1 linha).
          // Mesma altura topo/base (bloco 25): a linha cresce com a
          // fonte (IntrinsicSize.Min) e os três botões esticam juntos;
          // heightIn(min) sozinho deixava alturas diferentes quando um
          // rótulo crescia mais que os outros.
          Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier =
              Modifier.fillMaxWidth()
                .height(IntrinsicSize.Min)
                .heightIn(min = 48.dp)
                .testTag("timer_transport_row"),
          ) {
            OutlinedButton(
              onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                post(
                  "/api/timer",
                  JSONObject().putAll("action" to "adjust", "value" to -60, "explicit" to true),
                  null,
                )
              },
              shape = RoundedCornerShape(PanelRadius.button),
              contentPadding = PaddingValues(horizontal = 8.dp),
              modifier = Modifier.weight(1f).fillMaxHeight().testTag("timer_minus_button"),
            ) { Text("−1m", maxLines = 1, softWrap = false) }
            OutlinedButton(
              onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                post(
                  "/api/timer",
                  JSONObject().putAll("action" to "adjust", "value" to 60, "explicit" to true),
                  null,
                )
              },
              shape = RoundedCornerShape(PanelRadius.button),
              contentPadding = PaddingValues(horizontal = 8.dp),
              modifier = Modifier.weight(1f).fillMaxHeight().testTag("timer_plus_button"),
            ) { Text("+1m", maxLines = 1, softWrap = false) }
            OutlinedButton(
              onClick = {
                if (t.isRunning) confirmReset = true
                else {
                  haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                  post("/api/timer", JSONObject().put("action", "reset"), null)
                }
              },
              shape = RoundedCornerShape(PanelRadius.button),
              contentPadding = PaddingValues(horizontal = 8.dp),
              modifier = Modifier.weight(1f).fillMaxHeight().testTag("timer_reset_button"),
            ) { Text(context.str(R.string.timer_reset), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
          }
        }
        if (caps.showPresetsAndManual) {
          val presetColors = panelFilterChipColors()
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            listOf(1, 3, 5, 10).forEach { min ->
              FilterChip(
                selected = t.durationSeconds == min * 60,
                colors = presetColors,
                onClick = {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  post(
                    "/api/timer",
                    JSONObject().putAll("action" to "setDuration", "value" to min * 60, "explicit" to true),
                    null,
                  )
                },
                label = { Text("$min min", maxLines = 1) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
              )
            }
          }
          var customMin by remember { mutableStateOf("") }
          var customError by remember { mutableStateOf(false) }
          Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            // Campo Minutos e Aplicar na MESMA altura topo/base
            // (bloco 25): nada de height(56.dp) fixo — com fonte
            // grande o campo pedia mais que 56 e o rótulo/texto
            // cortava dentro da linha travada. IntrinsicSize.Min +
            // piso de 56: a linha cresce com o conteúdo e os dois
            // esticam juntos (fillMaxHeight).
            modifier =
              Modifier.fillMaxWidth()
                .height(IntrinsicSize.Min)
                .heightIn(min = 56.dp)
                .testTag("timer_custom_row"),
          ) {
            OutlinedTextField(
              customMin,
              { customMin = it.filter(Char::isDigit).take(3); customError = false },
              label = {
                Text(
                  stringResource(R.string.timer_custom_label),
                  maxLines = 1,
                  softWrap = false,
                  overflow = TextOverflow.Ellipsis,
                )
              },
              isError = customError,
              singleLine = true,
              shape = RoundedCornerShape(PanelRadius.button),
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              modifier = Modifier.weight(1f).fillMaxHeight().testTag("timer_custom_field"),
            )
            OutlinedButton(
              onClick = {
                val seconds = customTimerSeconds(customMin)
                if (seconds == null) customError = true
                else {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  post(
                    "/api/timer",
                    JSONObject().putAll("action" to "setDuration", "value" to seconds, "explicit" to true),
                    null,
                  )
                }
              },
              shape = RoundedCornerShape(PanelRadius.button),
              modifier = Modifier.fillMaxHeight().testTag("timer_custom_apply_button"),
            ) {
              Text(
                stringResource(R.string.timer_custom_apply),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
          if (customError) {
            Text(
              stringResource(R.string.timer_custom_invalid),
              color = ext.wine,
              style = MaterialTheme.typography.bodySmall,
            )
          }
        }
        if (caps.showScheduleButton) {
          val meetingTime =
            remember(s.settings, calendarJson) {
              val cal = Calendar.getInstance()
              meetingTimeToday(s.settings, calendarJson, cal.get(Calendar.DAY_OF_WEEK) - 1)
            }
          val targetMs =
            remember(meetingTime) {
              meetingTime?.let { hhmm ->
                val cal = Calendar.getInstance()
                cal.set(Calendar.HOUR_OF_DAY, hhmm.take(2).toInt())
                cal.set(Calendar.MINUTE, hhmm.drop(3).toInt())
                cal.set(Calendar.SECOND, 0)
                cal.timeInMillis
              } ?: 0L
            }
          if (scheduledZeroAtMs > 0L) {
            Row(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                stringResource(
                  R.string.timer_scheduled_note,
                  meetingTime ?: "%02d:%02d".format(
                    Calendar.getInstance().apply { timeInMillis = scheduledZeroAtMs }.get(Calendar.HOUR_OF_DAY),
                    Calendar.getInstance().apply { timeInMillis = scheduledZeroAtMs }.get(Calendar.MINUTE),
                  ),
                ),
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
              )
              TextButton(onClick = { onSchedule(0L) }) {
                Text(stringResource(R.string.timer_scheduled_cancel))
              }
            }
          } else if (meetingTime != null && targetMs > System.currentTimeMillis() && !t.isRunning) {
            OutlinedButton(
              onClick = { onSchedule(targetMs) },
              shape = RoundedCornerShape(PanelRadius.button),
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.timer_schedule_later, meetingTime)) }
          }
        }
        if (caps.showAutoCoverToggle) {
          MergedSwitchRow(
            title = stringResource(R.string.timer_auto_cover),
            body = stringResource(R.string.timer_auto_cover_body, s.settings.autoCoverDelaySeconds.coerceAtLeast(0)),
            checked = t.autoCover,
            onCheckedChange = { checked ->
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              post("/api/timer", JSONObject().putAll("action" to "autoCover", "value" to checked), null)
            },
            testTag = "timer_auto_cover_switch",
          )
        }
        val modeOptions =
          listOf(
            "timer" to context.str(R.string.home_timer),
            "stopwatch" to context.str(R.string.timer_stopwatch),
            "clock" to context.str(R.string.timer_clock),
          )
        com.example.ui.shell.PanelSegmentedControl(
          labels = modeOptions.map { it.second },
          selectedIndex = modeOptions.indexOfFirst { it.first == t.displayMode }.coerceAtLeast(0),
          onSelect = { index ->
            post(
              "/api/timer",
              JSONObject().putAll("action" to "displayMode", "value" to modeOptions[index].first),
              null,
            )
          },
          itemTestTags = modeOptions.map { "timer_mode_${it.first}" },
        )
      }
      }
    }
  }

  if (confirmReset) {
    AlertDialog(
      onDismissRequest = { confirmReset = false },
      title = { LocalizedSheetContent(context) { Text(stringResource(R.string.timer_reset_confirm_title)) } },
      text = { LocalizedSheetContent(context) { Text(stringResource(R.string.timer_reset_confirm_body)) } },
      confirmButton = {
        LocalizedSheetContent(context) {
        TextButton(
          onClick = {
            confirmReset = false
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            post("/api/timer", JSONObject().put("action", "reset"), null)
          }
        ) { Text(context.str(R.string.timer_reset), color = ext.wine) }
        }
      },
      dismissButton = {
        LocalizedSheetContent(context) {
        TextButton(onClick = { confirmReset = false }) { Text(context.str(R.string.common_cancel)) }
        }
      },
    )
  }
}

/**
 * Botão de cena 1:1 com `/painel` e `/remote` (`.scene-btn`): faixa superior colorida
 * de 3.5dp em repouso e preenchimento sólido na cor da cena quando ativa (com contraste AA).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SceneTileButton(
  label: String,
  accent: Color,
  active: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  activeFill: Color = accent,
  icon: ImageVector,
  onLongClick: (() -> Unit)? = null,
) {
  val ext = LocalMeetingPanelColors.current
  val bg = if (active) activeFill else ext.surfaceSoft
  val fg = if (active) bestOnColor(activeFill) else MaterialTheme.colorScheme.onSurface
  val border = if (active) BorderStroke(1.dp, activeFill) else BorderStroke(1.dp, ext.hairline)
  val shape = RoundedCornerShape(PanelRadius.button)
  androidx.compose.material3.Surface(
    shape = shape,
    color = bg,
    contentColor = fg,
    border = border,
    shadowElevation = if (active) 2.dp else 0.dp,
    modifier = modifier
      .heightIn(min = 50.dp)
      .clip(shape)
      .semantics {
        role = Role.Button
        if (active) stateDescription = "●"
      }
      .combinedClickable(
        onClick = onClick,
        onLongClick = onLongClick,
        onLongClickLabel = if (onLongClick != null) label else null,
      ),
  ) {
    Column(Modifier.fillMaxWidth()) {
      Box(
        Modifier
          .fillMaxWidth()
          .height(3.5.dp)
          .background(if (active) activeFill else accent)
      )
      Box(
        Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .padding(horizontal = 8.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(17.dp))
          Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
          )
        }
      }
    }
  }
}

/** Folha do relógio: única parte do TimerCard que lê o tick. */
@Composable
private fun TimerReadoutSlice(
  s: RemoteState,
  clock: LiveClock,
  caps: com.example.core.TimerModeCapabilities,
) {
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val t = s.timer
  val elapsedSec = clock.timerExtraSeconds(t)
  val elapsedMs = clock.timerElapsedMs(t)
  val shown =
    when {
      caps.isClock -> {
        val now = Calendar.getInstance()
        "%02d:%02d:%02d".format(
          now.get(Calendar.HOUR_OF_DAY),
          now.get(Calendar.MINUTE),
          now.get(Calendar.SECOND),
        )
      }
      // Exato do servidor/painel: duração − floor(elapsed/1s) (a
      // conta em ms truncava 1 s a mais e o app ficava atrás).
      caps.isStopwatch -> fmt(stopwatchSeconds(elapsedMs))
      else ->
        fmt(
          timerRemainingSeconds(t.durationSeconds, elapsedMs).coerceAtLeast(0)
            .let { if (t.durationSeconds > 0) it else t.remainingSeconds }
        )
    }
  val overtime = timerOvertimeSeconds(t, elapsedSec)
  var wasOvertime by remember(t.durationSeconds, t.displayMode) {
    mutableStateOf(overtime > 0)
  }
  LaunchedEffect(overtime > 0) {
    if (overtime > 0 && !wasOvertime) {
      haptics.performHapticFeedback(HapticFeedbackType.LongPress)
      delay(140)
      haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    wasOvertime = overtime > 0
  }
  Text(
    shown,
    fontSize = if (caps.isClock) 48.sp else 58.sp,
    lineHeight = if (caps.isClock) 54.sp else 62.sp,
    letterSpacing = (-1.6).sp,
    fontWeight = FontWeight.Bold,
    fontFamily = DisplayFontFamily,
    style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
    color = if (overtime > 0) ext.wine else MaterialTheme.colorScheme.onSurface,
    modifier = Modifier.testTag("timer_readout"),
  )
  if (caps.isClock) {
    Text(
      stringResource(R.string.timer_clock_hint),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
  } else if (caps.isStopwatch && t.durationSeconds > 0) {
    Text(
      stringResource(R.string.timer_target_duration, fmt(t.durationSeconds)),
      style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
      modifier = Modifier.testTag("stopwatch_target_label"),
    )
  }
  if (overtime > 0) {
    Text(
      stringResource(R.string.timer_overtime, fmt(overtime)),
      color = ext.wine,
      fontWeight = FontWeight.Bold,
      style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
    )
  }
  if (caps.showProgress && t.durationSeconds > 0) {
    val currentElapsed =
      t.durationSeconds - (t.remainingSeconds - if (t.isRunning) elapsedSec else 0)
    val frac = (currentElapsed.toFloat() / t.durationSeconds).coerceIn(0f, 1f)
    LinearProgressIndicator(
      progress = { frac },
      modifier = Modifier.fillMaxWidth().height(7.dp),
      color = if (overtime > 0) ext.wine else ext.tealAccent,
      trackColor = (if (overtime > 0) ext.wine else ext.tealAccent).copy(alpha = 0.14f),
      strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
      gapSize = 0.dp,
      drawStopIndicator = {},
    )
  }
}
