package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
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
import com.example.core.RemoteState
import com.example.core.WeekIdentity
import com.example.core.calendarMarks
import com.example.core.dateLabel
import com.example.core.filterCatalog
import com.example.core.isoWeekOf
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
import com.example.ui.theme.LocalMeetingPanelColors
import kotlinx.coroutines.CoroutineScope
import com.example.ui.theme.PanelControl
import com.example.ui.theme.PanelRadius
import com.example.ui.theme.bestOnColor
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
internal fun BusyButton(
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
internal fun NoteCard(text: String, warn: Boolean = false) {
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
    if (mode == "date") pickedDate?.let { isoWeekOf(it) }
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
    LocalizedSheetContent(context) {
    Column(
      Modifier.fillMaxWidth().sheetCap().imePadding().verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp).padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      SheetHeaderRow(
        context = context,
        eyebrow = context.str(R.string.week_eyebrow),
        title = context.str(R.string.guided_choose_week),
        onClose = onDismiss,
        backIcon = true,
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
  }


  confirm?.let { (id, specialMarks, isLive) ->
    AlertDialog(
      onDismissRequest = { confirm = null },
      title = {
        LocalizedSheetContent(context) {
        Text(
          if (isLive) context.str(R.string.week_live_title)
          else context.str(R.string.week_no_local_meeting)
        )
        }
      },
      text = {
        LocalizedSheetContent(context) {
        Text(
          (specialMarks.map { it.label }.distinct() +
            if (isLive) listOf(context.str(R.string.week_live_body))
            else emptyList())
            .joinToString(" · ") + context.str(R.string.week_load_anyway_q)
        )
        }
      },
      confirmButton = {
        LocalizedSheetContent(context) {
        TextButton(onClick = { confirm = null; load(id, confirmLive = isLive) }) {
          Text(context.str(R.string.week_load_anyway))
        }
        }
      },
      dismissButton = {
        LocalizedSheetContent(context) {
        TextButton(onClick = {
          confirm = null
          val labels = specialMarks.map { it.label }.distinct()
          if (labels.isNotEmpty()) onNotice(labels.joinToString(" · "))
        }) { Text(context.str(R.string.week_stay)) }
        }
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
    LocalizedSheetContent(context) {
    Column(
      Modifier.fillMaxWidth().sheetCap().imePadding()
        .padding(horizontal = 16.dp).padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      SheetHeaderRow(
        context = context,
        eyebrow = context.str(R.string.song_weekend_eyebrow),
        title = context.str(R.string.song_opening_title),
        onClose = onDismiss,
        backIcon = true,
      )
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
