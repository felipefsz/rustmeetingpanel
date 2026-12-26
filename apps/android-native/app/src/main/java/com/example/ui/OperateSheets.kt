package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.CalendarMark
import com.example.core.CatalogSong
import com.example.core.MediaTypeFilter
import com.example.core.RemoteMediaItem
import com.example.core.RemoteState
import com.example.core.WeekIdentity
import com.example.core.calendarMarks
import com.example.core.dateLabel
import com.example.core.filterCatalog
import com.example.core.filterMediaByType
import com.example.core.isoWeekOf
import com.example.core.mediaGroupOf
import com.example.core.mediaSaveBody
import com.example.core.openingSongBody
import com.example.core.parseSongCatalog
import com.example.core.refreshCurrentBody
import com.example.core.refreshWeekBody
import com.example.core.specialMarksInWeek
import com.example.core.watchtowerOpeningSong
import com.example.core.weekIdentity
import com.example.core.weekLoadIsLive
import com.example.network.RemoteApi
import com.example.network.RemoteApiException
import com.example.network.RemoteResponse
import com.example.ui.shell.FloatingBackButton
import com.example.ui.shell.PanelSegmentedControl
import com.example.ui.shell.glassBorder
import com.example.ui.shell.glassSurfaceColor
import com.example.ui.shell.glassAlpha
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.MediaStageBg
import kotlinx.coroutines.CoroutineScope
import com.example.ui.theme.PanelMotion
import com.example.ui.theme.PanelControl
import com.example.ui.theme.PanelRadius
import com.example.ui.theme.bestOnColor
import com.example.ui.theme.ensureContrast
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Editores de quem opera (bloco 6), paridade 1:1 com o /remote web, refinados:
 * - Sem rolagem aninhada em sheets com lista (um único LazyColumn + rodapé fixo no polegar).
 * - Ícone + barra + borda em NoteCard (não depende só de cor para daltônicos).
 * - Strings PT/EN completas e contraste WCAG AA via bestOnColor().
 * - Feedback tátil sutil em ações confirmadas.
 */

typealias OperatePoster = suspend (String, JSONObject, Long) -> Result<RemoteResponse>

@Composable
private fun SheetHead(eyebrow: String, title: String, onBack: (() -> Unit)? = null) {
  val ext = LocalMeetingPanelColors.current
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (onBack != null) FloatingBackButton(onBack, stringResource(R.string.nav_back_cd))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        eyebrow,
        style = MaterialTheme.typography.labelMedium,
        color = ext.tealAccent,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
      )
      Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
  }
}

@Composable
private fun BusyButton(
  label: String,
  busy: Boolean,
  enabled: Boolean,
  modifier: Modifier = Modifier,
  // Bloco 29: mesma caixa do campo de texto (65 dp medidos, cresce
  // com a fonte via heightIn — nunca height fixo). Bloco 30: o modal
  // de carregar semana pede o padrão menor (48 dp) explicitamente.
  minHeight: androidx.compose.ui.unit.Dp = PanelControl.fieldBoxHeight,
  onClick: () -> Unit,
) {
  Button(
    onClick = onClick,
    enabled = enabled && !busy,
    shape = RoundedCornerShape(PanelRadius.button),
    modifier = modifier.heightIn(min = minHeight),
  ) {
    if (busy) {
      CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
      Spacer(Modifier.width(8.dp))
    }
    Text(label, fontWeight = FontWeight.Bold)
  }
}

@Composable
private fun NoteCard(text: String, warn: Boolean = false) {
  val ext = LocalMeetingPanelColors.current
  val accent = if (warn) ext.wine else ext.tealAccent
  Card(
    shape = RoundedCornerShape(PanelRadius.card),
    colors =
      CardDefaults.cardColors(
        containerColor = if (warn) ext.wineSoft else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurface,
      ),
    border = BorderStroke(1.dp, if (warn) ext.wine.copy(alpha = 0.45f) else ext.hairline),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      Modifier.padding(12.dp).heightIn(min = 24.dp),
      verticalAlignment = Alignment.Top,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        if (warn) Icons.Rounded.WarningAmber else Icons.Rounded.Info,
        contentDescription = null,
        tint = accent,
        modifier = Modifier.padding(top = 1.dp).size(18.dp),
      )
      Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.weight(1f),
      )
    }
  }
}

// ---- escolher semana / data / semana atípica ----

/**
 * Bloco 30: botões do modal de carregar semana no padrão menor e
 * consistente do app (48 dp = alvo de toque mínimo, igual às demais
 * telas), não mais na caixa de 65 dp do campo (bloco 29) — Andrey
 * achou os botões grandes demais neste modal. Só aqui: os outros
 * formulários seguem alinhados ao campo. heightIn = piso, cresce
 * com a fonte.
 */
private val WEEK_BUTTON_HEIGHT = 48.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeekSheet(
  s: RemoteState,
  canOperate: Boolean,
  host: String,
  preview: Boolean,
  post: OperatePoster,
  onNotice: (String) -> Unit,
  // Escopo do PAI (tela): o /api/refresh sobrevive ao fechar a
  // folha; a pílula global assume o indicador. Null = escopo local
  // (previews/testes).
  parentScope: CoroutineScope? = null,
  // Refresh já em voo fora da folha (ex.: botão da Home): trava
  // carregar/atualizar aqui — nunca um 2º /api/refresh.
  refreshBusy: Boolean = false,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val haptics = LocalHapticFeedback.current
  val localScope = rememberCoroutineScope()
  val scope = parentScope ?: localScope
  // Folha ainda aberta? Callback tardio (refresh no escopo pai) não
  // fecha uma folha reaberta nem escreve erro numa folha morta:
  // fechada, o retorno vira aviso global.
  val sheetOpen = remember { object { var open = true } }
  DisposableEffect(Unit) { onDispose { sheetOpen.open = false } }
  val today = remember { LocalDate.now() }
  val initial = remember(s.meeting?.year, s.meeting?.week) {
    weekIdentity(s.meeting?.year ?: 0, s.meeting?.week ?: 0) ?: isoWeekOf(today)
  }
  var mode by remember { mutableStateOf("number") }
  var yearText by remember { mutableStateOf(initial.year.toString()) }
  var weekText by remember { mutableStateOf(initial.week.toString()) }
  var pickedDate by remember { mutableStateOf<LocalDate?>(null) }
  var marks by remember { mutableStateOf<List<CalendarMark>>(emptyList()) }
  var ownBusy by remember { mutableStateOf(false) }
  val busy = ownBusy || refreshBusy
  var error by remember { mutableStateOf<String?>(null) }
  var confirm by remember { mutableStateOf<Triple<WeekIdentity, List<CalendarMark>, Boolean>?>(null) }

  LaunchedEffect(host) {
    marks = calendarMarks(null, s.settings, s.visitWeek, today, context.calendarTexts(), appLocale(context))
    if (!preview) {
      RemoteApi().fetchJson(host, "/api/calendar").onSuccess { json ->
        marks = calendarMarks(json, s.settings, s.visitWeek, today, context.calendarTexts(), appLocale(context))
      }
    }
  }

  val identity: WeekIdentity? =
    if (mode == "date" && pickedDate != null) isoWeekOf(pickedDate!!)
    else weekIdentity(yearText.toIntOrNull() ?: 0, weekText.toIntOrNull() ?: 0)
  val special = identity?.let { specialMarksInWeek(marks, it) }.orEmpty()
  val weekMarks = identity?.let { id ->
    marks.filter { !it.endDate.isBefore(id.monday) && !it.date.isAfter(id.sunday) }
  }.orEmpty()
  val live = identity?.let { weekLoadIsLive(s, it) } ?: false

  fun load(id: WeekIdentity, confirmLive: Boolean) {
    if (busy) return
    ownBusy = true; error = null
    // Escopo pai: fechar a folha durante a carga NÃO cancela o
    // /api/refresh (a pílula global mostra o andamento).
    scope.launch {
      post("/api/refresh", refreshWeekBody(id, confirmLive), 90_000)
        .onSuccess {
          if (sheetOpen.open) ownBusy = false
          haptics.performHapticFeedback(HapticFeedbackType.LongPress)
          val labels = specialMarksInWeek(marks, id).map { it.label }.distinct()
          onNotice(
            if (labels.isEmpty()) context.str(R.string.home_program_updated)
            else context.str(R.string.week_program_updated_note) + labels.joinToString(" · ")
          )
          if (sheetOpen.open) onDismiss()
        }
        .onFailure { e ->
          if (!sheetOpen.open) {
            onNotice(e.userMessage(context, R.string.week_load_failed))
          } else {
            ownBusy = false
            if (e is RemoteApiException && e.errorCode == "liveMeeting" && !confirmLive) {
              confirm = Triple(id, specialMarksInWeek(marks, id), true)
            } else {
              error = e.userMessage(context, R.string.week_load_failed)
            }
          }
        }
    }
  }

  ModalBottomSheet(
    // Fecha mesmo durante a carga: o post vive no escopo pai e a
    // pílula global assume o indicador (travar a folha por 90 s
    // prendia o operador).
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
  ) {
    Column(
      Modifier.fillMaxWidth().sheetCap().imePadding().verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp).padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      SheetHead(
        context.str(R.string.week_eyebrow),
        context.str(R.string.guided_choose_week),
        onBack = onDismiss,
      )
      Text(
        context.str(
          R.string.week_current,
          s.meeting?.label?.ifBlank { null }
            ?: weekIdentity(s.meeting?.year ?: 0, s.meeting?.week ?: 0)
              ?.label(context.calendarTexts(), appLocale(context))
            ?: context.str(R.string.week_none_loaded),
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
          selected = mode == "number",
          onClick = { mode = "number" },
          enabled = !busy,
          label = { Text(context.str(R.string.week_number)) },
          modifier = Modifier.weight(1f).heightIn(min = WEEK_BUTTON_HEIGHT).testTag("week_mode_number"),
        )
        FilterChip(
          selected = mode == "date",
          onClick = { mode = "date" },
          enabled = !busy,
          label = { Text(context.str(R.string.week_calendar)) },
          modifier = Modifier.weight(1f).heightIn(min = WEEK_BUTTON_HEIGHT).testTag("week_mode_date"),
        )
      }
      if (mode == "number") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = yearText,
            onValueChange = { yearText = it.filter(Char::isDigit).take(4) },
            label = { Text(context.str(R.string.week_year_field)) },
            singleLine = true,
            enabled = !busy,
            shape = RoundedCornerShape(PanelRadius.button),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f).testTag("week_year_field"),
          )
          OutlinedTextField(
            value = weekText,
            onValueChange = { weekText = it.filter(Char::isDigit).take(2) },
            label = { Text(context.str(R.string.week_week_field)) },
            singleLine = true,
            enabled = !busy,
            shape = RoundedCornerShape(PanelRadius.button),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f).testTag("week_week_field"),
          )
        }
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.height(IntrinsicSize.Min),
        ) {
          OutlinedButton(
            onClick = {
              identity?.let {
                val p = isoWeekOf(it.monday.minusWeeks(1))
                yearText = p.year.toString(); weekText = p.week.toString()
              }
            },
            enabled = identity != null && !busy,
            shape = RoundedCornerShape(PanelRadius.button),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            modifier =
              Modifier.weight(1f).fillMaxHeight().heightIn(min = WEEK_BUTTON_HEIGHT)
                .testTag("week_prev_button"),
          ) { Text(
              context.str(R.string.week_previous),
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              textAlign = TextAlign.Center,
            ) }
          OutlinedButton(
            enabled = !busy,
            onClick = {
              val t = isoWeekOf(today)
              yearText = t.year.toString(); weekText = t.week.toString()
            },
            shape = RoundedCornerShape(PanelRadius.button),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            modifier =
              Modifier.weight(1f).fillMaxHeight().heightIn(min = WEEK_BUTTON_HEIGHT)
                .testTag("week_this_button"),
          ) { Text(
              context.str(R.string.week_this),
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              textAlign = TextAlign.Center,
            ) }
          OutlinedButton(
            onClick = {
              identity?.let {
                val n = isoWeekOf(it.monday.plusWeeks(1))
                yearText = n.year.toString(); weekText = n.week.toString()
              }
            },
            enabled = identity != null && !busy,
            shape = RoundedCornerShape(PanelRadius.button),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            modifier =
              Modifier.weight(1f).fillMaxHeight().heightIn(min = WEEK_BUTTON_HEIGHT)
                .testTag("week_next_button"),
          ) { Text(
              context.str(R.string.parts_next),
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              textAlign = TextAlign.Center,
            ) }
        }
      } else {
        // Calendário nativo igual ao painel/remote: marcas atípicas
        // (Celebração/assembleia/congresso/visita) no dia e na semana.
        WeekCalendar(
          selectedDate = pickedDate ?: identity?.monday,
          marks = marks,
          today = today,
          onPick = { day ->
            if (busy) return@WeekCalendar
            pickedDate = day
            val id = isoWeekOf(day)
            yearText = id.year.toString(); weekText = id.week.toString()
          },
        )
        Text(
          context.str(R.string.week_special_note),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      when {
        identity == null -> NoteCard(context.str(R.string.week_invalid), warn = true)
        else -> {
          Text(identity.label(context.calendarTexts(), appLocale(context)), fontWeight = FontWeight.SemiBold)
          weekMarks.forEach { mark -> NoteCard(mark.label, warn = mark.blocksLocalMeeting) }
          if (live) NoteCard(context.str(R.string.week_live_warning), warn = true)
        }
      }
      error?.let { NoteCard(it, warn = true) }
      if (busy) {
        Column(
          verticalArrangement = Arrangement.spacedBy(8.dp),
          // Sem liveRegion: quem anuncia é a pílula global (único
          // liveRegion do refresh; aqui é só visual).
          modifier = Modifier.fillMaxWidth().testTag("week_refresh_progress"),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(
              context.str(R.string.refresh_in_progress),
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.SemiBold,
            )
          }
          LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp))
        }
      }
      if (!canOperate) {
        NoteCard(context.str(R.string.week_view_only))
      } else {
        BusyButton(
          label = context.str(
            if (busy) R.string.refresh_in_progress else R.string.week_load
          ),
          busy = busy,
          enabled = identity != null,
          modifier = Modifier.fillMaxWidth().testTag("week_load_button"),
          minHeight = WEEK_BUTTON_HEIGHT,
        ) {
          val id = identity ?: return@BusyButton
          if (special.isNotEmpty() || live) confirm = Triple(id, special, live)
          else load(id, confirmLive = false)
        }
        OutlinedButton(
          onClick = {
            if (busy) return@OutlinedButton
            ownBusy = true; error = null
            scope.launch {
              post("/api/refresh", refreshCurrentBody(s), 90_000)
                .onSuccess {
                  if (sheetOpen.open) ownBusy = false
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  onNotice(context.str(R.string.home_program_updated))
                  if (sheetOpen.open) onDismiss()
                }
                .onFailure {
                  if (!sheetOpen.open) {
                    onNotice(it.userMessage(context, R.string.err_connection_failed))
                  } else {
                    ownBusy = false
                    error = it.userMessage(context, R.string.err_connection_failed)
                  }
                }
            }
          },
          enabled = !busy,
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.fillMaxWidth().heightIn(min = WEEK_BUTTON_HEIGHT).testTag("week_refresh_button"),
        ) {
          if (busy) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
          }
          Text(
            context.str(
              if (busy) R.string.refresh_in_progress else R.string.week_refresh_current
            )
          )
        }
      }
    }
  }


  confirm?.let { (id, specialMarks, isLive) ->
    AlertDialog(
      onDismissRequest = { confirm = null },
      title = {
        Text(
          if (isLive) context.str(R.string.week_live_title)
          else context.str(R.string.week_no_local_meeting)
        )
      },
      text = {
        Text(
          (specialMarks.map { it.label }.distinct() +
            if (isLive) listOf(context.str(R.string.week_live_body))
            else emptyList())
            .joinToString(" · ") + context.str(R.string.week_load_anyway_q)
        )
      },
      confirmButton = {
        TextButton(onClick = { confirm = null; load(id, confirmLive = isLive) }) {
          Text(context.str(R.string.week_load_anyway))
        }
      },
      dismissButton = {
        TextButton(onClick = {
          confirm = null
          val labels = specialMarks.map { it.label }.distinct()
          if (labels.isNotEmpty()) onNotice(labels.joinToString(" · "))
        }) { Text(context.str(R.string.week_stay)) }
      },
    )
  }
}

// ---- cântico inicial do fim de semana (sem rolagem aninhada) ----

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpeningSongSheet(
  s: RemoteState,
  canOperate: Boolean,
  host: String,
  preview: Boolean,
  post: OperatePoster,
  onNotice: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val scope = rememberCoroutineScope()
  val current = s.meeting?.openingSong
  val fallback = watchtowerOpeningSong(s)
  var catalog by remember { mutableStateOf<List<CatalogSong>>(emptyList()) }
  var status by remember { mutableStateOf("loading") }
  var query by remember { mutableStateOf("") }
  var selected by remember { mutableIntStateOf(current?.number ?: 0) }
  var busy by remember { mutableStateOf(false) }
  var error by remember { mutableStateOf<String?>(null) }

  LaunchedEffect(host) {
    if (preview) {
      catalog = (s.meeting?.songs.orEmpty() + s.meeting?.watchtowerSongs.orEmpty())
        .map { CatalogSong(it.number, it.title) }.distinctBy { it.number }
      status = "ready"
      return@LaunchedEffect
    }
    for (attempt in 0 until 20) {
      val songs = RemoteApi().fetchJson(host, "/api/song-catalog")
        .map { parseSongCatalog(it) }.getOrDefault(emptyList())
      if (songs.isNotEmpty()) {
        catalog = songs; status = "ready"; return@LaunchedEffect
      }
      status = if (attempt < 19) "loading" else "failed"
      delay(700)
    }
  }

  // Sem teto: o catálogo oficial cresce (já passou de 160) e vem
  // inteiro de /api/song-catalog; a LazyColumn virtualiza a lista.
  val filtered = filterCatalog(catalog, query)
  val currentBadge = stringResource(R.string.song_badge_current)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
  ) {
    Column(
      Modifier.fillMaxWidth().sheetCap().imePadding()
        .padding(horizontal = 16.dp).padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      SheetHead(context.str(R.string.song_weekend_eyebrow), context.str(R.string.song_opening_title), onDismiss)
      OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        label = { Text(context.str(R.string.song_search)) },
        singleLine = true,
        shape = RoundedCornerShape(PanelRadius.button),
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        modifier = Modifier.fillMaxWidth().testTag("song_search_field"),
      )
      LazyColumn(
        Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 380.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        item(key = "header_note", contentType = "header") {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              context.str(R.string.song_opening_body),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            NoteCard(
              when {
                current != null ->
                  context.str(
                    R.string.song_current,
                    current.title.ifBlank { context.str(R.string.song_label_plain, current.number) },
                  ) +
                    (fallback?.let {
                      context.str(
                        R.string.song_watchtower_would,
                        it.title.ifBlank { context.str(R.string.song_label_plain, it.number) },
                      )
                    } ?: "")
                fallback != null ->
                  context.str(
                    R.string.song_no_choice,
                    fallback.title.ifBlank { context.str(R.string.song_label_plain, fallback.number) },
                  )
                else -> context.str(R.string.song_none_selected)
              }
            )
          }
        }
        if (filtered.isEmpty()) {
          item(key = "empty", contentType = "empty") {
            Text(
              when (status) {
                "loading" -> context.str(R.string.song_loading)
                "failed" -> context.str(R.string.song_catalog_failed)
                else -> context.str(R.string.song_none_found)
              },
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(vertical = 8.dp),
            )
          }
        }
        items(filtered, key = { it.number }, contentType = { "song" }) { song ->
          val isSel = song.number == selected
          val isCurrent = song.number == (current?.number ?: -1)
          val songBg = if (isSel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
          val songFg = if (isSel) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
          Card(
            shape = RoundedCornerShape(PanelRadius.card),
            colors = CardDefaults.cardColors(
              containerColor = songBg,
              contentColor = songFg,
            ),
            border = BorderStroke(
              if (isSel) 2.dp else 1.dp,
              if (isSel) ext.tealAccent else ext.hairline,
            ),
            modifier = Modifier.fillMaxWidth()
              .combinedClickable(enabled = canOperate) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                selected = song.number
              },
          ) {
            Row(
              Modifier.padding(horizontal = 12.dp, vertical = 8.dp).heightIn(min = 48.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Surface(
                shape = RoundedCornerShape(PanelRadius.floating),
                color = if (isSel) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primaryContainer,
                contentColor = if (isSel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimaryContainer,
              ) {
                Text(
                  song.number.toString(),
                  Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                  fontWeight = FontWeight.Bold,
                  fontSize = 13.sp,
                  color = if (isSel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimaryContainer,
                )
              }
              Spacer(Modifier.width(10.dp))
              Text(
                song.title.ifBlank { context.str(R.string.song_label_plain, song.number) },
                Modifier.weight(1f),
                color = songFg,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
              if (isCurrent) {
                Surface(shape = RoundedCornerShape(PanelRadius.pill), color = MaterialTheme.colorScheme.primary) {
                  Text(
                    currentBadge,
                    Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                  )
                }
              } else if (isSel) {
                Icon(Icons.Rounded.Check, context.str(R.string.song_selected_cd), tint = ext.tealAccent)
              }
            }
          }
        }
      }
      error?.let { NoteCard(it, warn = true) }
      if (!canOperate) {
        NoteCard(context.str(R.string.song_view_only))
      } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = { selected = 0 },
            enabled = !busy && current != null && selected != 0,
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.weight(1f).heightIn(min = PanelControl.fieldBoxHeight).testTag("song_use_program_button"),
          ) { Text(context.str(R.string.song_use_program), maxLines = 1, overflow = TextOverflow.Ellipsis) }
          BusyButton(
            label = if (selected == 0) context.str(R.string.song_back_watchtower) else context.str(R.string.song_save),
            busy = busy,
            enabled = selected != (current?.number ?: 0),
            modifier = Modifier.weight(1f),
          ) {
            busy = true; error = null
            scope.launch {
              post("/api/weekend-opening-song", openingSongBody(selected), 45_000)
                .onSuccess {
                  busy = false
                  haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                  onNotice(
                    if (selected > 0) context.str(R.string.song_opening_updated)
                    else context.str(R.string.song_program_restored)
                  )
                  onDismiss()
                }
                .onFailure {
                  busy = false
                  error = it.userMessage(context, R.string.err_connection_failed)
                }
            }
          }
        }
      }
    }
  }
}

// ---- mídia: adicionar / editar ----

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaEditorSheet(
  edited: RemoteMediaItem?,
  post: OperatePoster,
  onSaved: (edited: RemoteMediaItem?, url: String) -> Unit,
  onDismiss: () -> Unit,
  previewContent: @Composable (RemoteMediaItem) -> Unit = {},
) {
  val context = LocalContext.current
  val ext = com.example.ui.theme.LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val scope = rememberCoroutineScope()
  var title by remember(edited?.key) {
    mutableStateOf(edited?.title?.ifBlank { edited.name } ?: "")
  }
  var type by remember(edited?.key) { mutableStateOf(if (edited?.isImage == true) "image" else "video") }
  var url by remember(edited?.key) { mutableStateOf(edited?.playUrl ?: "") }
  var poster by remember(edited?.key) { mutableStateOf(edited?.poster ?: "") }
  var busy by remember { mutableStateOf(false) }
  var error by remember { mutableStateOf<String?>(null) }
  val draftItem = remember(title, type, url, poster, edited) {
    RemoteMediaItem(
      id = edited?.id ?: "draft",
      sourceId = edited?.sourceId ?: "draft",
      title = title.trim(),
      name = title.trim(),
      partTitle = edited?.partTitle.orEmpty(),
      partId = edited?.partId.orEmpty(),
      sectionKey = edited?.sectionKey.orEmpty(),
      role = edited?.role.orEmpty(),
      type = type,
      url = url.trim(),
      videoUrl = if (type == "video") url.trim() else "",
      poster = poster.trim(),
      durationSeconds = edited?.durationSeconds ?: 0,
      number = edited?.number ?: 0,
      occurrence = edited?.occurrence ?: 0,
      available = true,
      official = edited?.official ?: false,
      sortOrder = edited?.sortOrder ?: 0.0,
      sourceOrder = edited?.sourceOrder ?: 0.0,
      scope = edited?.scope.orEmpty(),
      meetingType = edited?.meetingType.orEmpty(),
      profileId = edited?.profileId.orEmpty(),
      raw = org.json.JSONObject(),
    )
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
  ) {
    Column(
      Modifier.fillMaxWidth().sheetCap().imePadding().verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp).padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      SheetHead(
        context.str(R.string.media_eyebrow),
        if (edited == null) context.str(R.string.media_add) else context.str(R.string.media_edit),
        onDismiss,
      )
      if (edited?.official == true) {
        NoteCard(context.str(R.string.media_official_note))
      }
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          stringResource(R.string.live_preview_eyebrow),
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.Bold,
          color = ext.tealAccent,
        )
        Card(
          shape = RoundedCornerShape(PanelRadius.card),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = com.example.ui.shell.glassBorder(),
          modifier = Modifier.fillMaxWidth().testTag("media_editor_preview"),
        ) {
          Column {
            Box(
              Modifier
                .fillMaxWidth()
                .height(120.dp)
                .background(com.example.ui.theme.MediaStageBg),
              contentAlignment = Alignment.Center,
            ) {
              if (url.isNotBlank() || poster.isNotBlank()) {
                previewContent(draftItem)
              } else {
                Icon(
                  if (type == "image") Icons.Rounded.Image else Icons.Rounded.PlayArrow,
                  contentDescription = null,
                  tint = com.example.ui.theme.OnOverlayLight.copy(alpha = 0.72f),
                  modifier = Modifier.size(36.dp),
                )
              }
            }
            Row(
              Modifier.fillMaxWidth().padding(12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                title.trim().ifBlank { context.str(R.string.media_preview_untitled) },
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              val badgeBg = MaterialTheme.colorScheme.primaryContainer
              Surface(
                shape = RoundedCornerShape(PanelRadius.pill),
                color = badgeBg,
                contentColor = com.example.ui.theme.bestOnColor(badgeBg),
              ) {
                Text(
                  if (type == "image") context.str(R.string.media_image) else context.str(R.string.media_video),
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Bold,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
              }
            }
          }
        }
      }
      OutlinedTextField(
        value = title,
        onValueChange = { title = it },
        label = { Text(context.str(R.string.media_title_field)) },
        singleLine = true,
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().testTag("media_editor_title_field"),
      )
      val chipColors = com.example.ui.remote.panelFilterChipColors()
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
          selected = type == "video",
          colors = chipColors,
          onClick = { type = "video" },
          label = { Text(context.str(R.string.media_video)) },
          modifier = Modifier.weight(1f).heightIn(min = PanelControl.fieldBoxHeight).testTag("media_type_video_chip"),
        )
        FilterChip(
          selected = type == "image",
          colors = chipColors,
          onClick = { type = "image" },
          label = { Text(context.str(R.string.media_image)) },
          modifier = Modifier.weight(1f).heightIn(min = PanelControl.fieldBoxHeight).testTag("media_type_image_chip"),
        )
      }
      OutlinedTextField(
        value = url,
        onValueChange = { url = it },
        label = { Text(context.str(R.string.media_link_field)) },
        singleLine = true,
        shape = RoundedCornerShape(PanelRadius.button),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth(),
      )
      OutlinedTextField(
        value = poster,
        onValueChange = { poster = it },
        label = { Text(context.str(R.string.media_cover_link_field)) },
        singleLine = true,
        shape = RoundedCornerShape(PanelRadius.button),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth(),
      )
      Text(
        context.str(R.string.media_upload_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      error?.let { NoteCard(it, warn = true) }
      BusyButton(
        label = context.str(R.string.media_save),
        busy = busy,
        enabled = true,
        modifier = Modifier.fillMaxWidth().testTag("media_editor_save_button"),
      ) {
        if (url.isBlank()) {
          error = context.str(R.string.media_link_required)
          return@BusyButton
        }
        busy = true; error = null
        scope.launch {
          post("/api/media", mediaSaveBody(edited, title, type, url, poster), 60_000)
            .onSuccess {
              busy = false
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              onSaved(edited, url.trim())
              onDismiss()
            }
            .onFailure {
              busy = false
              error = it.userMessage(context, R.string.err_connection_failed)
            }
        }
      }
    }
  }
}

/** Indicador de estado compacto (paridade com .media-state-indicator do /remote). */
@Composable
fun MediaStatePill(
  label: String,
  active: Boolean,
  modifier: Modifier = Modifier,
) {
  val ext = LocalMeetingPanelColors.current
  val bg by animateColorAsState(
    if (active) MaterialTheme.colorScheme.primaryContainer
    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    tween(PanelMotion.QUICK_MS, easing = PanelMotion.ease),
    label = "mediaStateBg",
  )
  val border by animateColorAsState(
    if (active) ext.tealAccent else ext.hairline,
    tween(PanelMotion.QUICK_MS, easing = PanelMotion.ease),
    label = "mediaStateBorder",
  )
  val dot by animateColorAsState(
    if (active) ext.tealAccent else ext.muted,
    tween(PanelMotion.QUICK_MS, easing = PanelMotion.ease),
    label = "mediaStateDot",
  )
  Surface(
    shape = RoundedCornerShape(PanelRadius.pill),
    color = bg,
    border = BorderStroke(1.dp, border),
    modifier = modifier.heightIn(min = 34.dp),
  ) {
    Row(
      Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
      Text(
        label,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color =
          if (active) bestOnColor(MaterialTheme.colorScheme.primaryContainer)
          else ensureContrast(MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceVariant, 4.5f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/** Botão de cena de mídia (paridade com .scene-btn da .media-show-bar do /remote). */
@Composable
fun MediaSceneButton(
  label: String,
  hint: String,
  icon: ImageVector,
  active: Boolean,
  enabled: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  testTag: String? = null,
  // Bloco 19: flutuando sobre a lista (barra de Mídias) vira glass
  // como as outras barras; na folha de visão geral (floating=false)
  // segue sólido, inalterado.
  floating: Boolean = false,
  reduceTransparency: Boolean = false,
) {
  val ext = LocalMeetingPanelColors.current
  val fillAccent = MaterialTheme.colorScheme.primary
  val onFillAccent = bestOnColor(fillAccent)
  val lineAccent = ext.tealAccent
  val disabledBg = MaterialTheme.colorScheme.surfaceVariant
  val glassBg = glassSurfaceColor(reduceTransparency)
  val targetBg =
    when {
      active -> if (floating) fillAccent.copy(alpha = glassAlpha(reduceTransparency)) else fillAccent
      enabled -> if (floating) glassBg else MaterialTheme.colorScheme.surface
      else -> if (floating) disabledBg.copy(alpha = glassAlpha(reduceTransparency)) else disabledBg
    }
  val container by animateColorAsState(
    targetBg,
    tween(PanelMotion.QUICK_MS, easing = PanelMotion.ease),
    label = "mediaSceneBg",
  )
  val targetFg =
    when {
      active -> onFillAccent
      enabled -> MaterialTheme.colorScheme.onSurface
      else -> ensureContrast(MaterialTheme.colorScheme.onSurfaceVariant, disabledBg, 4.5f)
    }
  val content by animateColorAsState(
    targetFg,
    tween(PanelMotion.QUICK_MS, easing = PanelMotion.ease),
    label = "mediaSceneFg",
  )
  val hintColor =
    when {
      active -> targetFg.copy(alpha = 0.92f)
      enabled -> ensureContrast(MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surface, 4.5f)
      else -> ensureContrast(MaterialTheme.colorScheme.onSurfaceVariant, disabledBg, 4.5f)
    }
  val borderColor =
    when {
      active -> fillAccent
      enabled -> ext.hairline
      else -> ext.hairline.copy(alpha = 0.70f)
    }
  Surface(
    onClick = onClick,
    enabled = enabled,
    shape = RoundedCornerShape(if (floating) 22.dp else PanelRadius.button),
    color = container,
    border =
      if (floating && !active) glassBorder()
      else BorderStroke(if (active) 1.5.dp else 1.dp, borderColor),
    shadowElevation = if (floating) 4.dp else 0.dp,
    modifier =
      modifier
        .heightIn(min = 58.dp)
        .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
  ) {
    Column(Modifier.fillMaxWidth()) {
      Box(
        Modifier.fillMaxWidth().height(2.5.dp).background(
          when {
            active -> onFillAccent.copy(alpha = 0.35f)
            enabled -> lineAccent
            else -> ext.hairline.copy(alpha = 0.55f)
          }
        )
      )
      Column(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(16.dp))
          Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Text(
          hint,
          style = MaterialTheme.typography.labelSmall,
          color = hintColor,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaOverviewSheet(
  items: List<RemoteMediaItem>,
  selectedKey: String?,
  canOperate: Boolean,
  anyOnAir: Boolean,
  titleVisibleOnAir: Boolean = false,
  isOnAir: (RemoteMediaItem) -> Boolean,
  onSelect: (RemoteMediaItem) -> Unit,
  onShow: (RemoteMediaItem) -> Unit,
  onToggleTitle: (RemoteMediaItem) -> Unit = {},
  onDetails: (RemoteMediaItem) -> Unit,
  previewContent: @Composable (RemoteMediaItem) -> Unit = {},
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  var query by remember { mutableStateOf("") }
  var typeFilter by remember { mutableStateOf(MediaTypeFilter.ALL) }
  val filteredByType = remember(items, typeFilter) { filterMediaByType(items, typeFilter) }
  val filtered = remember(filteredByType, query) {
    if (query.isBlank()) filteredByType
    else filteredByType.filter {
      (it.title + " " + it.name + " " + mediaGroupOf(it, context.str(R.string.shell_segment_media)))
        .contains(query, ignoreCase = true)
    }
  }
  val selected =
    filtered.firstOrNull { it.key == selectedKey }
      ?: filtered.firstOrNull()
      ?: items.firstOrNull { it.key == selectedKey }
      ?: items.firstOrNull()
  val selIdxInFiltered = filtered.indexOfFirst { it.key == selected?.key }
  val selOnAir = selected != null && isOnAir(selected)
  // Verdade do overlay (bloco 25): título no ar mesmo com outra
  // pré-selecionada; toque oculta o que está na tela.
  val selTitleOn = titleVisibleOnAir
  val canToggleTitle = selTitleOn || (selected != null && selected.isImage && selected.available)
  val officialBadge = stringResource(R.string.media_badge_official)

  fun stepSelection(offset: Int) {
    if (filtered.size < 2) return
    val baseIdx = if (selIdxInFiltered >= 0) selIdxInFiltered else 0
    val next = filtered[(baseIdx + offset + filtered.size) % filtered.size]
    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    onSelect(next)
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
  ) {
    Column(
      Modifier.fillMaxWidth().sheetCap().imePadding()
        .padding(horizontal = 16.dp).padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      SheetHead(context.str(R.string.media_overview_eyebrow), context.str(R.string.media_overview), onDismiss)
      OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        label = { Text(context.str(R.string.media_overview_search)) },
        singleLine = true,
        shape = RoundedCornerShape(PanelRadius.button),
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon =
          if (query.isNotEmpty()) {
            {
              IconButton(onClick = { query = "" }) {
                Icon(Icons.Rounded.Close, stringResource(R.string.media_clear_search_cd))
              }
            }
          } else null,
        modifier = Modifier.fillMaxWidth(),
      )
      val filterOptions = listOf(
        MediaTypeFilter.ALL to R.string.media_filter_all,
        MediaTypeFilter.VIDEO to R.string.media_filter_videos,
        MediaTypeFilter.IMAGE to R.string.media_filter_images,
      )
      PanelSegmentedControl(
        labels = filterOptions.map { stringResource(it.second) },
        selectedIndex = filterOptions.indexOfFirst { it.first == typeFilter }.coerceAtLeast(0),
        onSelect = { idx -> typeFilter = filterOptions[idx].first },
        itemTestTags = listOf("overview_filter_all", "overview_filter_videos", "overview_filter_images"),
      )

      // Barra de status (paridade com .media-state-indicator do /remote).
      Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        MediaStatePill(
          label = if (anyOnAir) context.str(R.string.seal_on_air) else context.str(R.string.media_state_hidden),
          active = anyOnAir,
          modifier = Modifier.weight(1f),
        )
        MediaStatePill(
          label = if (titleVisibleOnAir) context.str(R.string.media_title_visible) else context.str(R.string.media_state_title_hidden),
          active = titleVisibleOnAir,
          modifier = Modifier.weight(1f),
        )
      }

      // Cartão de prévia da mídia selecionada com setas Anterior/Próxima (só seleciona antes de colocar no ar).
      selected?.let { sel ->
        Card(
          shape = RoundedCornerShape(PanelRadius.card),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(if (selOnAir) 2.dp else 1.5.dp, if (selOnAir) ext.tealAccent else ext.ministry),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(Modifier.fillMaxWidth()) {
            Row(
              Modifier.fillMaxWidth().padding(10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Box(
                Modifier.width(88.dp).height(56.dp)
                  .clip(RoundedCornerShape(PanelRadius.floating))
                  .background(MediaStageBg),
                contentAlignment = Alignment.Center,
              ) {
                previewContent(sel)
              }
              Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  context.str(R.string.parts_selected).uppercase(),
                  style = MaterialTheme.typography.labelSmall,
                  color = if (selOnAir) ext.tealAccent else ext.ministry,
                  fontWeight = FontWeight.Bold,
                  letterSpacing = 0.5.sp,
                )
                Text(
                  sel.title.ifBlank { sel.name },
                  style = MaterialTheme.typography.bodyMedium,
                  fontWeight = FontWeight.Bold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  listOfNotNull(
                    if (sel.isImage) context.str(R.string.media_image) else context.str(R.string.media_video),
                    if (sel.durationSeconds > 0) "%d:%02d".format(sel.durationSeconds / 60, sel.durationSeconds % 60) else null,
                    if (!sel.available) context.str(R.string.media_unavailable) else null,
                    if (selOnAir) context.str(R.string.media_on_air_suffix) else null,
                  ).joinToString(" · "),
                  style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              IconButton(
                onClick = { onDetails(sel) },
                modifier = Modifier.testTag("overview_details_button"),
              ) {
                Icon(Icons.Rounded.Info, context.str(R.string.common_details), tint = ext.tealAccent)
              }
            }
            if (filtered.size > 1) {
              Box(Modifier.fillMaxWidth().height(1.dp).background(ext.hairline.copy(alpha = 0.65f)))
              Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                IconButton(
                  onClick = { stepSelection(-1) },
                  modifier = Modifier.testTag("overview_prev_button"),
                ) {
                  Icon(Icons.AutoMirrored.Rounded.ArrowBack, context.str(R.string.media_prev))
                }
                Text(
                  if (selIdxInFiltered >= 0) "${selIdxInFiltered + 1} / ${filtered.size}"
                  else "${filtered.size}",
                  style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  fontWeight = FontWeight.SemiBold,
                  modifier = Modifier.weight(1f),
                  textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                IconButton(
                  onClick = { stepSelection(1) },
                  modifier = Modifier.testTag("overview_next_button"),
                ) {
                  Icon(Icons.AutoMirrored.Rounded.ArrowForward, context.str(R.string.media_next))
                }
              }
            }
          }
        }
      }

      LazyColumn(
        Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 220.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (filtered.isEmpty()) {
          item(key = "media_empty", contentType = "empty") {
            Text(
              context.str(R.string.media_none_found),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        var lastGroup = ""
        filtered.forEach { item ->
          val group = mediaGroupOf(item, context.str(R.string.shell_segment_media))
          if (group != lastGroup) {
            lastGroup = group
            item(key = "group:$group", contentType = "section") {
              Text(
                group.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = ext.tealAccent,
                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
              )
            }
          }
          item(key = item.key, contentType = "media") {
            val onAir = isOnAir(item)
            val isSel = item.key == selected?.key
            val rowBg =
              when {
                onAir -> MaterialTheme.colorScheme.primaryContainer
                isSel -> MaterialTheme.colorScheme.secondaryContainer
                else -> MaterialTheme.colorScheme.surface
              }
            val rowFg =
              if (onAir || isSel) bestOnColor(rowBg)
              else MaterialTheme.colorScheme.onSurface
            val rowSubFg =
              if (onAir || isSel) ensureContrast(MaterialTheme.colorScheme.onSurfaceVariant, rowBg, 4.5f)
              else MaterialTheme.colorScheme.onSurfaceVariant
            Card(
              shape = RoundedCornerShape(PanelRadius.card),
              colors = CardDefaults.cardColors(
                containerColor = rowBg,
                contentColor = rowFg,
              ),
              border = BorderStroke(
                if (onAir || isSel) 2.dp else 1.dp,
                when {
                  onAir -> ext.tealAccent
                  isSel -> ext.ministry
                  else -> ext.hairline
                },
              ),
              modifier = Modifier.fillMaxWidth().combinedClickable(
                onClick = {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  onSelect(item)
                },
                onLongClick = {
                  haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                  onDetails(item)
                },
              ),
            ) {
              Row(
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(Modifier.weight(1f)) {
                  Text(
                    item.title.ifBlank { item.name },
                    color = rowFg,
                    fontWeight = if (isSel || onAir) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    listOfNotNull(
                      if (item.isImage) context.str(R.string.media_image) else context.str(R.string.media_video),
                      if (item.durationSeconds > 0)
                        "%d:%02d".format(item.durationSeconds / 60, item.durationSeconds % 60)
                      else null,
                      if (!item.available) context.str(R.string.media_unavailable) else null,
                      if (item.official) officialBadge else context.str(R.string.media_your_copy),
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = rowSubFg,
                  )
                }
                if (onAir) {
                  val badgeBg = MaterialTheme.colorScheme.primary
                  val badgeFg = bestOnColor(badgeBg)
                  Surface(shape = RoundedCornerShape(PanelRadius.pill), color = badgeBg, contentColor = badgeFg) {
                    Text(
                      context.str(R.string.media_on_air_suffix),
                      Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                      color = badgeFg,
                      fontSize = 12.sp,
                      fontWeight = FontWeight.Bold,
                    )
                  }
                } else if (isSel) {
                  Icon(
                    Icons.Rounded.Check,
                    context.str(R.string.parts_selected),
                    tint = ensureContrast(ext.ministry, rowBg, 3.0f),
                  )
                }
              }
            }
          }
        }
      }
      Text(
        context.str(R.string.media_overview_hint_arrows),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (canOperate) {
        Row(
          Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          MediaSceneButton(
            label = when {
              selOnAir -> context.str(R.string.seal_on_air)
              anyOnAir -> context.str(R.string.media_update)
              else -> context.str(R.string.media_show_action)
            },
            hint = when {
              selOnAir -> context.str(R.string.media_show_hint_hide)
              anyOnAir -> context.str(R.string.media_show_hint_swap)
              else -> context.str(R.string.media_show_hint_selected)
            },
            icon = Icons.Rounded.PlayArrow,
            active = selOnAir,
            enabled = selected != null,
            onClick = { selected?.let(onShow) },
            modifier = Modifier.weight(1f),
            testTag = "overview_show_button",
          )
          MediaSceneButton(
            label = if (selTitleOn) context.str(R.string.media_title_visible) else context.str(R.string.media_show_title),
            hint = when {
              selTitleOn -> context.str(R.string.media_title_tap_hide)
              selected?.isImage != true -> context.str(R.string.media_title_images_only)
              !selected.available -> context.str(R.string.media_unavailable)
              else -> context.str(R.string.media_state_title_hidden)
            },
            icon = Icons.Rounded.Title,
            active = selTitleOn,
            enabled = canToggleTitle,
            onClick = { selected?.let(onToggleTitle) },
            modifier = Modifier.weight(1f),
            testTag = "overview_title_button",
          )
        }
      }
    }
  }
}

/** Linha do cântico inicial (fim de semana) p/ aba Mídias/Início. */
@Composable
fun OpeningSongRow(s: RemoteState, onClick: () -> Unit) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val current = s.meeting?.openingSong
  val fallback = watchtowerOpeningSong(s)
  Card(
    shape = RoundedCornerShape(PanelRadius.card),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, ext.hairline),
    modifier = Modifier.fillMaxWidth().combinedClickable { onClick() },
  ) {
    Row(
      Modifier.padding(12.dp).heightIn(min = 56.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(Icons.Rounded.MusicNote, null, tint = ext.tealAccent)
      Spacer(Modifier.width(12.dp))
      Column(Modifier.weight(1f)) {
        Text(
          context.str(R.string.song_opening_eyebrow),
          style = MaterialTheme.typography.labelMedium,
          color = ext.tealAccent,
          fontWeight = FontWeight.Bold,
        )
        Text(
          current?.title?.ifBlank { context.str(R.string.song_label_plain, current.number) }
            ?: fallback?.let {
              context.str(
                R.string.song_watchtower_prefix,
                it.title.ifBlank { context.str(R.string.song_label_plain, it.number) },
              ) + context.str(R.string.song_tap_choose_suffix)
            }
            ?: context.str(R.string.song_none_tap_choose),
          fontWeight = FontWeight.SemiBold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Icon(
        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(22.dp),
      )
    }
  }
}
