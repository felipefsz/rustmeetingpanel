package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.CalendarMark
import com.example.core.CatalogSong
import com.example.core.RemoteMediaItem
import com.example.core.RemoteState
import com.example.core.WeekIdentity
import com.example.core.calendarMarks
import com.example.core.dateLabel
import com.example.core.filterCatalog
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
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.ui.shell.FloatingBackButton
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.PanelRadius
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Editores de quem opera (bloco 6), paridade 1:1 com o /remote web:
 * escolher semana/data/semana atípica, cântico inicial do fim de semana
 * (informado vence a Sentinela) e mídia adicionar/editar + visão geral.
 * Ações no polegar (rodapé da sheet), raios do painel, sem botão morto
 * p/ só-ver. Upload/settings/update seguem só no PC por desenho.
 */

/** POST com resultado (fecha sheet só no sucesso); timeout p/ ação lenta. */
typealias OperatePoster = suspend (String, JSONObject, Long) -> Result<RemoteResponse>

@Composable
private fun SheetHead(eyebrow: String, title: String, onBack: (() -> Unit)? = null) {
  val ext = LocalMeetingPanelColors.current
  Row(
    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    // Voltar redondo flutuante estilo Instagram nas sheets internas.
    if (onBack != null) FloatingBackButton(onBack, stringResource(R.string.nav_back_cd))
    Column {
      Text(eyebrow, style = MaterialTheme.typography.labelMedium,
        color = ext.tealAccent, fontWeight = FontWeight.Bold)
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
  onClick: () -> Unit,
) {
  Button(
    onClick = onClick,
    enabled = enabled && !busy,
    shape = RoundedCornerShape(PanelRadius.button),
    modifier = modifier.heightIn(min = 52.dp),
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
  Card(
    shape = RoundedCornerShape(PanelRadius.card),
    colors = CardDefaults.cardColors(
      containerColor = if (warn) ext.wineSoft else MaterialTheme.colorScheme.surfaceVariant),
    border = BorderStroke(1.dp, ext.hairline),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Text(text, Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
  }
}

// ---- escolher semana / data / semana atípica ----

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeekSheet(
  s: RemoteState,
  canOperate: Boolean,
  host: String,
  preview: Boolean,
  post: OperatePoster,
  onNotice: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val ext = LocalMeetingPanelColors.current
  val scope = rememberCoroutineScope()
  val today = remember { LocalDate.now() }
  val initial = remember(s.meeting?.year, s.meeting?.week) {
    weekIdentity(s.meeting?.year ?: 0, s.meeting?.week ?: 0) ?: isoWeekOf(today)
  }
  var mode by remember { mutableStateOf("number") }
  var yearText by remember { mutableStateOf(initial.year.toString()) }
  var weekText by remember { mutableStateOf(initial.week.toString()) }
  var pickedDate by remember { mutableStateOf<LocalDate?>(null) }
  var showDatePicker by remember { mutableStateOf(false) }
  var marks by remember { mutableStateOf<List<CalendarMark>>(emptyList()) }
  var busy by remember { mutableStateOf(false) }
  var error by remember { mutableStateOf<String?>(null) }
  var confirm by remember { mutableStateOf<Triple<WeekIdentity, List<CalendarMark>, Boolean>?>(null) }

  LaunchedEffect(host) {
    // Marcas manuais já valem sem rede; /api/calendar completa (hub).
    marks = calendarMarks(null, s.settings, s.visitWeek, today)
    if (!preview) {
      RemoteApi().fetchJson(host, "/api/calendar").onSuccess { json ->
        marks = calendarMarks(json, s.settings, s.visitWeek, today)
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
    busy = true; error = null
    scope.launch {
      post("/api/refresh", refreshWeekBody(id, confirmLive), 90_000)
        .onSuccess {
          busy = false
          val labels = specialMarksInWeek(marks, id).map { it.label }.distinct()
          onNotice(
            if (labels.isEmpty()) "Programa atualizado."
            else "Programa atualizado. " + labels.joinToString(" · "))
          onDismiss()
        }
        .onFailure { e ->
          busy = false
          // Corrida: reunião começou entre abrir e carregar → confirma.
          if (e is RemoteApiException && e.errorCode == "liveMeeting" && !confirmLive) {
            confirm = Triple(id, specialMarksInWeek(marks, id), true)
          } else {
            error = e.message ?: "Não foi possível carregar a semana."
          }
        }
    }
  }

  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      Modifier.padding(horizontal = 16.dp).navigationBarsPadding()
        .padding(bottom = 16.dp).verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      SheetHead("REUNIÃO", "Escolher semana", onDismiss)
      Text(
        "Atual: " + (s.meeting?.label?.ifBlank { null }
          ?: weekIdentity(s.meeting?.year ?: 0, s.meeting?.week ?: 0)?.label()
          ?: "nenhuma reunião carregada"),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = mode == "number", onClick = { mode = "number" },
          label = { Text("Número da semana") }, modifier = Modifier.weight(1f).heightIn(min = 48.dp))
        FilterChip(selected = mode == "date", onClick = { mode = "date" },
          label = { Text("Calendário") }, modifier = Modifier.weight(1f).heightIn(min = 48.dp))
      }
      if (mode == "number") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = yearText,
            onValueChange = { yearText = it.filter(Char::isDigit).take(4) },
            label = { Text("Ano") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
          )
          OutlinedTextField(
            value = weekText,
            onValueChange = { weekText = it.filter(Char::isDigit).take(2) },
            label = { Text("Semana") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = {
              identity?.let { val p = isoWeekOf(it.monday.minusWeeks(1))
                yearText = p.year.toString(); weekText = p.week.toString() }
            },
            enabled = identity != null,
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
          ) { Text("Semana anterior") }
          OutlinedButton(
            onClick = {
              val t = isoWeekOf(today)
              yearText = t.year.toString(); weekText = t.week.toString()
            },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
          ) { Text("Esta semana") }
          OutlinedButton(
            onClick = {
              identity?.let { val n = isoWeekOf(it.monday.plusWeeks(1))
                yearText = n.year.toString(); weekText = n.week.toString() }
            },
            enabled = identity != null,
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
          ) { Text("Próxima") }
        }
      } else {
        OutlinedButton(
          onClick = { showDatePicker = true },
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) {
          Text(pickedDate?.let { "Data: ${dateLabel(it)}" } ?: "Escolher data no calendário")
        }
        Text(
          "Semanas marcadas são atípicas: assembleia, congresso ou Celebração " +
            "avisam antes de carregar.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      when {
        identity == null ->
          NoteCard("Semana inválida — confira ano (2000–2100) e semana (1–53).", warn = true)
        else -> {
          Text(identity.label(), fontWeight = FontWeight.SemiBold)
          weekMarks.forEach { mark ->
            NoteCard(mark.label, warn = mark.blocksLocalMeeting)
          }
          if (live) {
            NoteCard("Reunião em andamento: carregar outra semana troca o programa no meio dela.",
              warn = true)
          }
        }
      }
      error?.let { NoteCard(it, warn = true) }
      if (!canOperate) {
        NoteCard("Somente leitura neste aparelho — escolher semana pede o papel de operação.")
      } else {
        BusyButton(
          label = "Carregar semana",
          busy = busy,
          enabled = identity != null,
          modifier = Modifier.fillMaxWidth(),
        ) {
          val id = identity ?: return@BusyButton
          if (special.isNotEmpty() || live) confirm = Triple(id, special, live)
          else load(id, confirmLive = false)
        }
        OutlinedButton(
          onClick = {
            if (busy) return@OutlinedButton
            busy = true; error = null
            scope.launch {
              post("/api/refresh", refreshCurrentBody(s), 90_000)
                .onSuccess { busy = false; onNotice("Programa atualizado."); onDismiss() }
                .onFailure { busy = false; error = it.message }
            }
          },
          enabled = !busy,
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text("Atualizar semana atual") }
      }
    }
  }

  if (showDatePicker) {
    val pickerState = rememberDatePickerState(
      initialSelectedDateMillis =
        (pickedDate ?: identity?.monday ?: today)
          .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
      onDismissRequest = { showDatePicker = false },
      confirmButton = {
        TextButton(onClick = {
          pickerState.selectedDateMillis?.let { ms ->
            pickedDate = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
          }
          showDatePicker = false
        }) { Text("Usar esta data") }
      },
      dismissButton = {
        TextButton(onClick = { showDatePicker = false }) { Text("Cancelar") }
      },
    ) { DatePicker(state = pickerState) }
  }

  confirm?.let { (id, specialMarks, isLive) ->
    AlertDialog(
      onDismissRequest = { confirm = null },
      title = { Text(if (isLive) "Reunião em andamento" else "Sem reunião local nesta semana") },
      text = {
        Text(
          (specialMarks.map { it.label }.distinct() +
            if (isLive) listOf("Carregar outra semana agora troca o programa no meio da reunião.")
            else emptyList())
            .joinToString(" · ") + " Carregar esta semana mesmo assim?")
      },
      confirmButton = {
        TextButton(onClick = { confirm = null; load(id, confirmLive = isLive) }) {
          Text("Carregar mesmo assim")
        }
      },
      dismissButton = {
        TextButton(onClick = {
          confirm = null
          val labels = specialMarks.map { it.label }.distinct()
          if (labels.isNotEmpty()) onNotice(labels.joinToString(" · "))
        }) { Text("Ficar nesta semana") }
      },
    )
  }
}

// ---- cântico inicial do fim de semana ----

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
  val ext = LocalMeetingPanelColors.current
  val scope = rememberCoroutineScope()
  val current = s.meeting?.openingSong
  val fallback = watchtowerOpeningSong(s)
  var catalog by remember { mutableStateOf<List<CatalogSong>>(emptyList()) }
  var status by remember { mutableStateOf("loading") } // loading|ready|failed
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
    // Catálogo pode estar aquecendo no PC: tenta de novo, como o remote.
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

  val filtered = filterCatalog(catalog, query).take(160)
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      Modifier.padding(horizontal = 16.dp).navigationBarsPadding()
        .padding(bottom = 16.dp).verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      SheetHead("FIM DE SEMANA", "Cântico de abertura", onDismiss)
      Text(
        "Escolha um cântico de Cante de Coração para Jeová — Reuniões para abrir " +
          "esta reunião. A escolha informada vence o primeiro cântico da Sentinela " +
          "e vale só para esta semana e idioma.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      NoteCard(
        when {
          current != null ->
            "Atual: ${current.title.ifBlank { "Cântico ${current.number}" }}" +
              (fallback?.let { " · Sentinela traria ${it.title.ifBlank { "Cântico ${it.number}" }}" }
                ?: "")
          fallback != null ->
            "Sem escolha informada: vale o primeiro da Sentinela — " +
              fallback.title.ifBlank { "Cântico ${fallback.number}" } + "."
          else -> "Nenhum cântico selecionado."
        })
      OutlinedTextField(
        value = query, onValueChange = { query = it },
        label = { Text("Buscar por número ou nome") }, singleLine = true,
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        modifier = Modifier.fillMaxWidth(),
      )
      LazyColumn(
        Modifier.fillMaxWidth().heightIn(max = 340.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (filtered.isEmpty()) {
          item {
            Text(
              when (status) {
                "loading" -> "Carregando cânticos…"
                "failed" -> "Não foi possível carregar o catálogo do PC agora."
                else -> "Nenhum cântico encontrado."
              },
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(vertical = 8.dp),
            )
          }
        }
        items(filtered, key = { it.number }) { song ->
          val isSel = song.number == selected
          val isCurrent = song.number == (current?.number ?: -1)
          Card(
            shape = RoundedCornerShape(PanelRadius.card),
            colors = CardDefaults.cardColors(
              containerColor =
                if (isSel) ext.tealAccent.copy(alpha = 0.14f)
                else MaterialTheme.colorScheme.surface),
            border = BorderStroke(if (isSel) 2.dp else 1.dp,
              if (isSel) ext.tealAccent else ext.hairline),
            modifier = Modifier.fillMaxWidth()
              .combinedClickable(enabled = canOperate) { selected = song.number },
          ) {
            Row(
              Modifier.padding(horizontal = 12.dp, vertical = 8.dp).heightIn(min = 48.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Surface(shape = RoundedCornerShape(PanelRadius.floating),
                color = ext.tealAccent.copy(alpha = 0.16f)) {
                Text(song.number.toString(),
                  Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                  fontWeight = FontWeight.Bold, fontSize = 13.sp)
              }
              Spacer(Modifier.width(10.dp))
              Text(song.title.ifBlank { "Cântico ${song.number}" },
                Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
              if (isCurrent) {
                Surface(shape = RoundedCornerShape(PanelRadius.pill),
                  color = ext.tealAccent) {
                  Text("atual", Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
              } else if (isSel) {
                Icon(Icons.Rounded.Check, "Selecionado", tint = ext.tealAccent)
              }
            }
          }
        }
      }
      error?.let { NoteCard(it, warn = true) }
      if (!canOperate) {
        NoteCard("Somente leitura neste aparelho — trocar o cântico pede o papel de operação.")
      } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = { selected = 0 },
            enabled = !busy && current != null && selected != 0,
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.weight(1f).heightIn(min = 52.dp),
          ) { Text("Usar programação") }
          BusyButton(
            label = if (selected == 0) "Voltar à Sentinela" else "Salvar cântico",
            busy = busy,
            enabled = selected != (current?.number ?: 0),
            modifier = Modifier.weight(1.2f),
          ) {
            busy = true; error = null
            scope.launch {
              post("/api/weekend-opening-song", openingSongBody(selected), 45_000)
                .onSuccess {
                  busy = false
                  onNotice(
                    if (selected > 0) "Cântico de abertura atualizado."
                    else "A programação voltou a ser usada no início.")
                  onDismiss()
                }
                .onFailure { busy = false; error = it.message }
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
) {
  val scope = rememberCoroutineScope()
  var title by remember(edited?.key) {
    mutableStateOf(edited?.title?.ifBlank { edited.name } ?: "")
  }
  var type by remember(edited?.key) { mutableStateOf(if (edited?.isImage == true) "image" else "video") }
  var url by remember(edited?.key) { mutableStateOf(edited?.playUrl ?: "") }
  var poster by remember(edited?.key) { mutableStateOf(edited?.poster ?: "") }
  var busy by remember { mutableStateOf(false) }
  var error by remember { mutableStateOf<String?>(null) }

  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      Modifier.padding(horizontal = 16.dp).navigationBarsPadding()
        .padding(bottom = 16.dp).verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      SheetHead("MÍDIA", if (edited == null) "Adicionar mídia" else "Editar mídia", onDismiss)
      if (edited?.official == true) {
        NoteCard(
          "Mídia oficial: salvar cria a sua cópia editada nesta congregação/semana; " +
            "excluir a cópia depois traz o original de volta.")
      }
      OutlinedTextField(
        value = title, onValueChange = { title = it },
        label = { Text("Título") }, singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = type == "video", onClick = { type = "video" },
          label = { Text("Vídeo") }, modifier = Modifier.weight(1f).heightIn(min = 48.dp))
        FilterChip(selected = type == "image", onClick = { type = "image" },
          label = { Text("Imagem") }, modifier = Modifier.weight(1f).heightIn(min = 48.dp))
      }
      OutlinedTextField(
        value = url, onValueChange = { url = it },
        label = { Text("Link da mídia (https)") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth(),
      )
      OutlinedTextField(
        value = poster, onValueChange = { poster = it },
        label = { Text("Link da capa (opcional)") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth(),
      )
      Text(
        "Enviar arquivo do aparelho fica só no PC; aqui entra por link, " +
          "como no controle remoto web.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      error?.let { NoteCard(it, warn = true) }
      BusyButton(
        label = "Salvar mídia",
        busy = busy,
        enabled = true,
        modifier = Modifier.fillMaxWidth(),
      ) {
        if (url.isBlank()) {
          error = "Informe o link da mídia."
          return@BusyButton
        }
        busy = true; error = null
        scope.launch {
          post("/api/media", mediaSaveBody(edited, title, type, url, poster), 60_000)
            .onSuccess { busy = false; onSaved(edited, url.trim()); onDismiss() }
            .onFailure { busy = false; error = it.message }
        }
      }
    }
  }
}

// ---- mídia: visão geral agrupada ----

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaOverviewSheet(
  items: List<RemoteMediaItem>,
  selectedKey: String?,
  canOperate: Boolean,
  anyOnAir: Boolean,
  isOnAir: (RemoteMediaItem) -> Boolean,
  onSelect: (RemoteMediaItem) -> Unit,
  onShow: (RemoteMediaItem) -> Unit,
  onDetails: (RemoteMediaItem) -> Unit,
  onDismiss: () -> Unit,
) {
  val ext = LocalMeetingPanelColors.current
  var query by remember { mutableStateOf("") }
  val filtered = remember(items, query) {
    if (query.isBlank()) items
    else items.filter {
      (it.title + " " + it.name + " " + mediaGroupOf(it)).contains(query, ignoreCase = true)
    }
  }
  val selected = items.firstOrNull { it.key == selectedKey } ?: items.firstOrNull()
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      Modifier.padding(horizontal = 16.dp).navigationBarsPadding()
        .padding(bottom = 16.dp).verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      SheetHead("MÍDIAS", "Visão geral", onDismiss)
      OutlinedTextField(
        value = query, onValueChange = { query = it },
        label = { Text("Buscar na visão geral") }, singleLine = true,
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        modifier = Modifier.fillMaxWidth(),
      )
      LazyColumn(
        Modifier.fillMaxWidth().heightIn(max = 420.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (filtered.isEmpty()) {
          item { Text("Nenhuma mídia encontrada.",
            color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        var lastGroup = ""
        filtered.forEach { item ->
          val group = mediaGroupOf(item)
          if (group != lastGroup) {
            lastGroup = group
            item(key = "group:$group") {
              Text(group.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold, color = ext.tealAccent,
                modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
            }
          }
          item(key = item.key) {
            val onAir = isOnAir(item)
            val isSel = item.key == selected?.key
            Card(
              shape = RoundedCornerShape(PanelRadius.card),
              colors = CardDefaults.cardColors(
                containerColor =
                  if (isSel && !onAir) ext.ministry.copy(alpha = 0.10f)
                  else MaterialTheme.colorScheme.surface),
              border = BorderStroke(
                if (onAir || isSel) 2.dp else 1.dp,
                when { onAir -> ext.tealAccent; isSel -> ext.ministry; else -> ext.hairline }),
              modifier = Modifier.fillMaxWidth().combinedClickable(
                onClick = { onSelect(item) },
                onLongClick = { onDetails(item) },
              ),
            ) {
              Row(
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(Modifier.weight(1f)) {
                  Text(item.title.ifBlank { item.name },
                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                  Text(
                    listOfNotNull(
                      if (item.isImage) "Imagem" else "Vídeo",
                      if (item.durationSeconds > 0)
                        "%d:%02d".format(item.durationSeconds / 60, item.durationSeconds % 60)
                      else null,
                      if (!item.available) "indisponível" else null,
                      if (item.official) "oficial" else "sua cópia",
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                if (onAir) {
                  Surface(shape = RoundedCornerShape(PanelRadius.pill), color = ext.tealAccent) {
                    Text("no ar", Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                      color = MaterialTheme.colorScheme.onPrimary,
                      fontSize = 11.sp, fontWeight = FontWeight.Bold)
                  }
                } else if (isSel) {
                  Icon(Icons.Rounded.Check, "Selecionada", tint = ext.ministry)
                }
              }
            }
          }
        }
      }
      Text(
        "Toque seleciona; segure para detalhes.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (canOperate) {
        Button(
          onClick = { selected?.let(onShow) },
          enabled = selected != null,
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) {
          Text(
            when {
              selected != null && isOnAir(selected) -> "No ar — tirar do ar"
              anyOnAir -> "Atualizar"
              else -> "Exibir"
            },
            fontWeight = FontWeight.Bold,
          )
        }
      }
    }
  }
}

/** Linha do cântico inicial (fim de semana) p/ aba Mídias/Início. */
@Composable
fun OpeningSongRow(s: RemoteState, onClick: () -> Unit) {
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
        Text("CÂNTICO INICIAL", style = MaterialTheme.typography.labelMedium,
          color = ext.tealAccent, fontWeight = FontWeight.Bold)
        Text(
          current?.title?.ifBlank { "Cântico ${current.number}" }
            ?: fallback?.let {
              "Sentinela: " + it.title.ifBlank { "Cântico ${it.number}" } + " — tocar p/ escolher"
            }
            ?: "Nenhum cântico selecionado — tocar para escolher",
          fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
      }
      Text("›", fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}
