package com.example.ui.remote

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.RemoteState
import com.example.data.DeviceStorage
import com.example.network.RemoteApi
import com.example.ui.sheetCap
import com.example.ui.str
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.PanelRadius
import com.example.ui.theme.bestOnColor
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class HistorySyncState {
  LOADING,
  SYNCED,
  STALE,
  LOCAL_FALLBACK,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MeetingHistorySheet(
  s: RemoteState,
  host: String,
  onDismiss: () -> Unit,
  isPreview: Boolean = false,
  canOperate: Boolean = false,
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val clipboard = remember(context) { context.getSystemService(ClipboardManager::class.java) }
  val store = remember(context) { LocalMeetingHistoryStore(context) }
  val deviceStorage = remember(context) { DeviceStorage(context.applicationContext) }
  val api = remember { RemoteApi() }
  val scope = rememberCoroutineScope()
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  var refreshTick by remember { mutableIntStateOf(0) }
  var fetchGeneration by remember { mutableIntStateOf(0) }
  var isRefreshing by remember { mutableStateOf(false) }
  var syncState by remember { mutableStateOf(HistorySyncState.LOADING) }
  var serverEntries by remember { mutableStateOf<List<MeetingHistoryEntry>>(emptyList()) }
  var localEntries by remember { mutableStateOf<List<MeetingHistoryEntry>>(emptyList()) }
  var expandedId by rememberSaveable { mutableStateOf<String?>(null) }
  var selectedProfileId by rememberSaveable { mutableStateOf("all") }
  var statusFilter by remember { mutableStateOf(HistoryStatusFilter.ALL) }
  var searchQuery by rememberSaveable { mutableStateOf("") }
  var visibleCount by rememberSaveable { mutableIntStateOf(20) }
  var exportingPdf by remember { mutableStateOf(false) }
  var exportingCsv by remember { mutableStateOf(false) }
  var confirmClearLocal by remember { mutableStateOf(false) }
  var pendingDeleteEntry by remember { mutableStateOf<MeetingHistoryEntry?>(null) }
  var lastDeletedEntry by remember { mutableStateOf<MeetingHistoryEntry?>(null) }
  var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

  // Restaura preferência local do filtro de status (sem armazenar tokens).
  LaunchedEffect(deviceStorage) {
    val saved = runCatching { deviceStorage.historyStatusFilter.first() }.getOrDefault("ALL")
    HistoryStatusFilter.entries.firstOrNull { it.name == saved }?.let { statusFilter = it }
  }

  LaunchedEffect(host, refreshTick, isPreview) {
    val generation = ++fetchGeneration
    if (refreshTick > 0) isRefreshing = true
    syncState = HistorySyncState.LOADING
    localEntries = withContext(Dispatchers.IO) { store.load() }
    if (isPreview || host.isBlank()) {
      syncState = if (isPreview) HistorySyncState.STALE else HistorySyncState.LOCAL_FALLBACK
      isRefreshing = false
      return@LaunchedEffect
    }
    api
      .fetchJson(host, "/api/history")
      .onSuccess { json ->
        if (generation != fetchGeneration) return@onSuccess
        val parsed = parseHistoryResponseJson(json, HistorySource.SERVER)
        serverEntries = parsed
        syncState = HistorySyncState.SYNCED
        localEntries =
          withContext(Dispatchers.IO) {
            store.markServerSeen(parsed.map { it.id })
            store.load()
          }
      }
      .onFailure {
        if (generation != fetchGeneration) return@onFailure
        // Com dados do PC já na tela, é "desatualizado", não reserva local.
        syncState =
          if (serverEntries.isNotEmpty()) HistorySyncState.STALE
          else HistorySyncState.LOCAL_FALLBACK
      }
    isRefreshing = false
  }

  // Cópia local só do PC atual e, p/ só-ver, só da congregação ativa
  // (mesma regra do Rust); prévia não expõe cache real.
  val visibleLocal =
    remember(localEntries, host, canOperate, s.activeProfileId, isPreview) {
      if (isPreview || host.isBlank()) emptyList()
      else
        localEntries.filter {
          it.host == host && (canOperate || it.profileId == s.activeProfileId)
        }
    }
  val merged =
    remember(serverEntries, visibleLocal) {
      mergeHistoryEntries(serverEntries, visibleLocal)
    }
  val entriesById =
    remember(merged) {
      merged.associateBy { it.id }
    }
  val profileOptions =
    remember(merged) {
      merged
        .map { it.profileId to it.profileName.ifBlank { it.profileId } }
        .distinctBy { it.first }
    }
  val tolerance = (s.settings.timelinePacingToleranceSeconds.takeIf { it > 0 } ?: 30).coerceIn(5, 300)
  val filtered =
    remember(merged, selectedProfileId, statusFilter, searchQuery, tolerance) {
      filterHistoryEntries(
        entries = merged,
        profileId = selectedProfileId,
        statusFilter = statusFilter,
        query = searchQuery,
        toleranceSeconds = tolerance,
      )
    }
  val hasActiveFilter =
    searchQuery.isNotBlank() || statusFilter != HistoryStatusFilter.ALL || selectedProfileId != "all"
  val summary =
    remember(filtered, tolerance) {
      computePacingSummary(filtered, toleranceSeconds = tolerance)
    }
  val topBehind =
    remember(filtered, tolerance) {
      computeTopBehindParts(filtered, toleranceSeconds = tolerance, limit = 4)
    }
  val weekPrefix = context.str(R.string.history_week_prefix)
  val trendPoints =
    remember(filtered, tolerance, weekPrefix) {
      buildPacingTrendPoints(filtered, toleranceSeconds = tolerance, weekPrefix = weekPrefix)
    }
  val activeCongregationLabel =
    remember(selectedProfileId, profileOptions, s.activeProfile) {
      if (selectedProfileId == "all") {
        s.activeProfile?.congregationName?.ifBlank { s.activeProfile?.name }.orEmpty()
      } else {
        profileOptions.firstOrNull { it.first == selectedProfileId }?.second.orEmpty()
      }
    }

  fun selectStatusFilter(next: HistoryStatusFilter) {
    statusFilter = next
    scope.launch { runCatching { deviceStorage.setHistoryStatusFilter(next.name) } }
  }

  fun exportPdf() {
    if (exportingPdf || filtered.isEmpty()) return
    exportingPdf = true
    val entriesSnap = filtered
    val summarySnap = summary
    val topSnap = topBehind
    val congSnap = activeCongregationLabel
    val labels =
      HistoryPdfLabels(
        title = context.str(R.string.history_title),
        eyebrow = context.str(R.string.history_eyebrow),
        congregationPrefix = context.str(R.string.history_export_congregation),
        generatedAt = runCatching { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date()) }.getOrDefault(""),
        averageLabel = context.str(R.string.history_summary_header),
        meetingsCount = context.getString(R.string.history_count_format, entriesSnap.size),
        aheadLabel = context.str(R.string.history_tone_ahead),
        onTrackLabel = context.str(R.string.history_tone_on_track),
        behindLabel = context.str(R.string.history_tone_behind),
        unknownLabel = context.str(R.string.history_tone_unknown),
        trendHeader = context.str(R.string.history_trend_header),
        topBehindHeader = context.str(R.string.history_top_behind_title),
        topBehindSub = { count, avg -> context.getString(R.string.history_top_behind_sub, count, avg) },
        recentHeader = context.str(R.string.history_export_recent),
        colMeeting = context.str(R.string.history_pdf_col_meeting),
        colPlanned = context.str(R.string.history_pdf_col_planned),
        colActual = context.str(R.string.history_pdf_col_actual),
        colDelta = context.str(R.string.history_pdf_col_delta),
        weekPrefix = weekPrefix,
        pageFooter = { page, total -> context.getString(R.string.history_pdf_page_footer, page, total) },
      )
    scope.launch {
      val result =
        withContext(Dispatchers.IO) {
          runCatching {
            val bytes =
              renderHistoryPdfBytes(
                entries = entriesSnap,
                summary = summarySnap,
                topBehind = topSnap,
                congregationLabel = congSnap,
                toleranceSeconds = tolerance,
                labels = labels,
              )
            writeHistoryExportToCache(
              dir = File(context.cacheDir, "reports"),
              fileName = "historico-ritmo.pdf",
              bytes = bytes,
            )
          }
        }
      // Seletor abre na main thread, com a Activity real (idioma
      // forçado troca o LocalContext por contexto sem Activity).
      if (!isActive) return@launch
      val shared =
        result.mapCatching { file ->
          val activity = context.findReportActivity() ?: error("sem Activity")
          shareHistoryExportFile(activity, file, "application/pdf", context.str(R.string.history_title))
            .getOrThrow()
        }
      exportingPdf = false
      lastDeletedEntry = null
      feedback =
        if (shared.isSuccess) context.str(R.string.history_pdf_ready_feedback) to false
        else context.str(R.string.history_pdf_failed_feedback) to true
    }
  }

  fun exportCsv() {
    if (exportingCsv || filtered.isEmpty()) return
    exportingCsv = true
    val entriesSnap = filtered
    val labels =
      HistoryCsvLabels(
        colDate = context.str(R.string.history_csv_col_date),
        colWeek = context.str(R.string.history_csv_col_week),
        colProfile = context.str(R.string.history_csv_col_profile),
        colMeeting = context.str(R.string.history_pdf_col_meeting),
        colPlannedSec = context.str(R.string.history_csv_col_planned_sec),
        colActualSec = context.str(R.string.history_csv_col_actual_sec),
        colDeltaSec = context.str(R.string.history_csv_col_delta_sec),
        colCompleted = context.str(R.string.history_csv_col_completed),
        colTotal = context.str(R.string.history_csv_col_total),
        colSource = context.str(R.string.history_csv_col_source),
        sourceServer = context.str(R.string.history_source_server),
        sourceLocal = context.str(R.string.history_source_local),
      )
    scope.launch {
      val result =
        withContext(Dispatchers.IO) {
          runCatching {
            val csv = buildHistoryCsv(entries = entriesSnap, labels = labels)
            writeHistoryExportToCache(
              dir = File(context.cacheDir, "reports"),
              fileName = "historico-ritmo.csv",
              bytes = csv.toByteArray(Charsets.UTF_8),
            )
          }
        }
      if (!isActive) return@launch
      val shared =
        result.mapCatching { file ->
          val activity = context.findReportActivity() ?: error("sem Activity")
          shareHistoryExportFile(activity, file, "text/csv", context.str(R.string.history_title))
            .getOrThrow()
        }
      exportingCsv = false
      lastDeletedEntry = null
      feedback =
        if (shared.isSuccess) context.str(R.string.history_csv_ready_feedback) to false
        else context.str(R.string.history_csv_failed_feedback) to true
    }
  }

  fun buildExportText(): String =
    buildHistorySummaryText(
      entries = filtered,
      summary = summary,
      congregationLabel = activeCongregationLabel,
      toleranceSeconds = tolerance,
      labels =
        HistoryExportLabels(
          title = context.str(R.string.history_title),
          congregationPrefix = context.str(R.string.history_export_congregation),
          averageLabel = context.str(R.string.history_summary_header),
          meetingsCount = { n -> context.getString(R.string.history_count_format, n) },
          aheadLabel = context.str(R.string.history_tone_ahead),
          onTrackLabel = context.str(R.string.history_tone_on_track),
          behindLabel = context.str(R.string.history_tone_behind),
          unknownLabel = context.str(R.string.history_tone_unknown),
          weekPrefix = weekPrefix,
          recentHeader = context.str(R.string.history_export_recent),
        ),
    )

  if (confirmClearLocal) {
    AlertDialog(
      onDismissRequest = { confirmClearLocal = false },
      title = { Text(context.str(R.string.history_clear_local_title)) },
      text = { Text(context.str(R.string.history_clear_local_body)) },
      confirmButton = {
        TextButton(
          onClick = {
            confirmClearLocal = false
            scope.launch {
              withContext(Dispatchers.IO) { store.clear() }
              localEntries = emptyList()
              lastDeletedEntry = null
              feedback = context.str(R.string.history_clear_done_feedback) to false
            }
          },
          modifier = Modifier.testTag("history_confirm_clear_local"),
        ) {
          Text(context.str(R.string.history_clear_local_confirm), color = ext.wine)
        }
      },
      dismissButton = {
        TextButton(onClick = { confirmClearLocal = false }) {
          Text(context.str(R.string.common_cancel))
        }
      },
    )
  }

  pendingDeleteEntry?.let { target ->
    val targetLabel = target.dateRange.ifBlank { target.date }.ifBlank { "—" }
    AlertDialog(
      onDismissRequest = { pendingDeleteEntry = null },
      title = { Text(context.str(R.string.history_delete_entry_title)) },
      text = { Text(context.getString(R.string.history_delete_entry_body, targetLabel)) },
      confirmButton = {
        TextButton(
          onClick = {
            pendingDeleteEntry = null
            scope.launch {
              localEntries = withContext(Dispatchers.IO) { store.delete(target.id); store.load() }
              lastDeletedEntry = target
              feedback = context.str(R.string.history_entry_deleted_feedback) to false
            }
          },
          modifier = Modifier.testTag("history_confirm_delete_entry"),
        ) {
          Text(context.str(R.string.history_delete_entry_confirm), color = ext.wine)
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingDeleteEntry = null }) {
          Text(context.str(R.string.common_cancel))
        }
      },
    )
  }

  // `sheetCap()` fica na coluna raiz INTERNA (nunca no ModalBottomSheet),
  // igual ao Relatório e Ajustes — evita a barra inferior aparecer por baixo.
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
  ) {
      Column(
          Modifier
            .fillMaxWidth()
            .sheetCap()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp)
            .testTag("meeting_history_sheet"),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                context.str(R.string.history_eyebrow),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = ext.tealAccent,
              )
              Text(
                context.str(R.string.history_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
              )
            }
            IconButton(
              onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                refreshTick += 1
              },
              enabled = !isRefreshing && !isPreview,
              modifier = Modifier.size(48.dp).testTag("history_refresh_button"),
            ) {
              if (isRefreshing) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = ext.tealAccent)
              } else {
                Icon(
                  Icons.Rounded.Refresh,
                  contentDescription = context.str(R.string.history_refresh_cd),
                  tint = ext.tealAccent,
                )
              }
            }
            IconButton(
              onClick = onDismiss,
              modifier = Modifier.size(48.dp).testTag("history_close_button"),
            ) {
              Icon(Icons.Rounded.Close, contentDescription = context.str(R.string.legal_close))
            }
          }

          // Selo de origem (sincronizado com PC vs cache local) + limpar cache local
          Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            val (badgeIcon, badgeText, badgeTint) =
              when (syncState) {
                HistorySyncState.LOADING ->
                  Triple(Icons.Rounded.History, context.str(R.string.history_sync_loading), ext.muted)
                HistorySyncState.SYNCED ->
                  Triple(Icons.Rounded.CloudDone, context.str(R.string.history_sync_pc), ext.online)
                HistorySyncState.STALE ->
                  Triple(
                    Icons.Rounded.CloudOff,
                    context.str(if (isPreview) R.string.history_preview_notice else R.string.history_sync_stale),
                    ext.amber,
                  )
                HistorySyncState.LOCAL_FALLBACK ->
                  Triple(Icons.Rounded.PhoneAndroid, context.str(R.string.history_sync_local_fallback), ext.amber)
              }
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = badgeTint.copy(alpha = 0.14f),
            ) {
              Row(
                Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                if (syncState == HistorySyncState.LOADING) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 2.dp,
                    color = badgeTint,
                  )
                } else {
                  Icon(badgeIcon, contentDescription = null, tint = badgeTint, modifier = Modifier.size(14.dp))
                }
                Text(
                  text = badgeText,
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.SemiBold,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                )
              }
            }
          }

          // Aviso discreto quando está sem resposta do PC (com botão tentar novamente)
          if (syncState == HistorySyncState.LOCAL_FALLBACK && host.isNotBlank()) {
            Surface(
              shape = RoundedCornerShape(PanelRadius.card),
              color = ext.amber.copy(alpha = 0.12f),
              border = BorderStroke(1.dp, ext.amber.copy(alpha = 0.35f)),
              modifier = Modifier.fillMaxWidth().testTag("history_offline_banner"),
            ) {
              Row(
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(Icons.Rounded.CloudOff, contentDescription = null, tint = ext.amber, modifier = Modifier.size(18.dp))
                Text(
                  text = context.str(R.string.history_offline_notice),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.weight(1f),
                )
                TextButton(
                  onClick = { refreshTick += 1 },
                  modifier = Modifier.heightIn(min = 48.dp),
                ) {
                  Text(context.str(R.string.retry_now), style = MaterialTheme.typography.labelMedium)
                }
              }
            }
          }

          if (profileOptions.size > 1) {
            Text(context.str(R.string.history_export_congregation), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = ext.tealAccent)
            Row(
              Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              FilterChip(
                selected = selectedProfileId == "all",
                onClick = { selectedProfileId = "all" },
                label = { Text(context.str(R.string.history_filter_all)) },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = ext.tealAccent,
                  selectedLabelColor = bestOnColor(ext.tealAccent),
                ),
                modifier = Modifier.heightIn(min = 48.dp),
              )
              profileOptions.forEach { (id, name) ->
                FilterChip(
                  selected = selectedProfileId == id,
                  onClick = { selectedProfileId = id },
                  label = { Text(name, maxLines = 1) },
                  colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = ext.tealAccent,
                    selectedLabelColor = bestOnColor(ext.tealAccent),
                  ),
                  modifier = Modifier.heightIn(min = 48.dp),
                )
              }
            }
          }

          feedback?.let { (message, isError) ->
            val tint = if (isError) ext.wine else ext.online
            Surface(
              shape = RoundedCornerShape(PanelRadius.button),
              color = tint.copy(alpha = 0.14f),
              modifier =
                Modifier
                  .fillMaxWidth()
                  .semantics { liveRegion = LiveRegionMode.Polite }
                  .testTag("history_feedback_banner"),
            ) {
              Row(
                Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  if (isError) Icons.Rounded.CloudOff else Icons.Rounded.CheckCircle,
                  contentDescription = null,
                  tint = tint,
                  modifier = Modifier.size(16.dp),
                )
                Text(
                  text = message,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.weight(1f),
                )
                lastDeletedEntry?.let { deleted ->
                  TextButton(
                    onClick = {
                      scope.launch {
                        localEntries =
                          withContext(Dispatchers.IO) { store.upsert(deleted); store.load() }
                        lastDeletedEntry = null
                        feedback = context.str(R.string.history_entry_restored_feedback) to false
                      }
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("history_undo_delete_button"),
                  ) {
                    Text(
                      text = context.str(R.string.history_undo_action),
                      style = MaterialTheme.typography.labelMedium,
                      fontWeight = FontWeight.Bold,
                      color = ext.tealAccent,
                    )
                  }
                }
              }
            }
          }

          if (merged.isNotEmpty()) {
            OutlinedTextField(
              value = searchQuery,
              onValueChange = { searchQuery = it },
              singleLine = true,
              label = { Text(context.str(R.string.history_search_placeholder), maxLines = 1, overflow = TextOverflow.Ellipsis) },
              placeholder = {
                Text(
                  context.str(R.string.history_search_placeholder),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              },
              leadingIcon = {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = ext.tealAccent)
              },
              trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                  IconButton(
                    onClick = { searchQuery = "" },
                    modifier = Modifier.size(48.dp),
                  ) {
                    Icon(
                      Icons.Rounded.Close,
                      contentDescription = context.str(R.string.history_search_clear_cd),
                    )
                  }
                }
              },
              shape = RoundedCornerShape(PanelRadius.card),
              modifier = Modifier.fillMaxWidth().testTag("history_search_input"),
            )

            Text(context.str(R.string.history_filter_status), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = ext.tealAccent)
            Row(
              Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              val statusChips =
                listOf(
                  HistoryStatusFilter.ALL to R.string.history_filter_all,
                  HistoryStatusFilter.AHEAD to R.string.history_tone_ahead,
                  HistoryStatusFilter.ON_TRACK to R.string.history_tone_on_track,
                  HistoryStatusFilter.BEHIND to R.string.history_tone_behind,
                )
              statusChips.forEach { (filter, labelRes) ->
                FilterChip(
                  selected = statusFilter == filter,
                  onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    selectStatusFilter(filter)
                  },
                  label = { Text(context.str(labelRes), maxLines = 1) },
                  colors =
                    FilterChipDefaults.filterChipColors(
                      selectedContainerColor = ext.tealAccent,
                      selectedLabelColor = bestOnColor(ext.tealAccent),
                    ),
                  modifier = Modifier.heightIn(min = 48.dp).testTag("history_filter_${filter.name.lowercase()}"),
                )
              }
            }
          }

          if (syncState == HistorySyncState.LOADING && merged.isEmpty()) {
            HistoryLoadingSkeleton()
          } else if (merged.isEmpty()) {
            EmptyStateCard(
              icon = Icons.Rounded.History,
              title = context.str(R.string.history_empty_title),
              body = context.str(R.string.history_empty_body),
              actionLabel = if (host.isNotBlank() && !isPreview && syncState != HistorySyncState.LOCAL_FALLBACK) context.str(R.string.retry_now) else null,
              onAction = if (host.isNotBlank() && !isPreview && syncState != HistorySyncState.LOCAL_FALLBACK) ({ refreshTick += 1 }) else null,
              modifier = Modifier.testTag("history_empty_state"),
            )
          } else if (filtered.isEmpty() && hasActiveFilter) {
            EmptyStateCard(
              icon = Icons.Rounded.Search,
              title = context.str(R.string.history_filter_empty_title),
              body = context.str(R.string.history_filter_empty_body),
              actionLabel = context.str(R.string.history_filter_clear_action),
              onAction = {
                searchQuery = ""
                selectStatusFilter(HistoryStatusFilter.ALL)
                selectedProfileId = "all"
              },
              modifier = Modifier.testTag("history_filter_empty_state"),
            )
          } else {
            HistorySummaryHero(summary = summary)

            // Ações de exportar/copiar resumo em texto puro, PDF A4 e CSV (sem sair da folha)
            Row(
              Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedButton(
                onClick = {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  val text = buildExportText()
                  clipboard?.setPrimaryClip(ClipData.newPlainText(context.str(R.string.history_title), text))
                  lastDeletedEntry = null
                  feedback = context.str(R.string.history_copied_feedback) to false
                },
                shape = RoundedCornerShape(PanelRadius.button),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("history_copy_button"),
              ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(context.str(R.string.history_copy_summary), maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
              OutlinedButton(
                onClick = {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  val text = buildExportText()
                  val sendIntent =
                    Intent(Intent.ACTION_SEND).apply {
                      type = "text/plain"
                      putExtra(Intent.EXTRA_SUBJECT, context.str(R.string.history_title))
                      putExtra(Intent.EXTRA_TEXT, text)
                    }
                  runCatching {
                    (context.findReportActivity() ?: error("sem Activity")).startActivity(Intent.createChooser(sendIntent, context.str(R.string.history_share_summary)))
                  }.onFailure {
                    lastDeletedEntry = null
                    feedback = context.str(R.string.history_share_failed) to true
                  }
                },
                shape = RoundedCornerShape(PanelRadius.button),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("history_share_button"),
              ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(context.str(R.string.history_share_summary), maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
            }

            Row(
              Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedButton(
                onClick = {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  exportPdf()
                },
                enabled = !exportingPdf,
                shape = RoundedCornerShape(PanelRadius.button),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("history_pdf_button"),
              ) {
                if (exportingPdf) {
                  CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                } else {
                  Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(context.str(R.string.history_export_pdf), maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
              OutlinedButton(
                onClick = {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  exportCsv()
                },
                enabled = !exportingCsv,
                shape = RoundedCornerShape(PanelRadius.button),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("history_csv_button"),
              ) {
                if (exportingCsv) {
                  CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                } else {
                  Icon(Icons.Rounded.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(context.str(R.string.history_export_csv), maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
            }


            if (trendPoints.isNotEmpty()) {
              PacingTrendChartCard(
                points = trendPoints,
                summary = summary,
                entriesById = entriesById,
              )
            }

            if (topBehind.isNotEmpty()) {
              TopBehindPartsCard(insights = topBehind)
            }

            filtered.take(visibleCount).forEach { entry ->
              HistoryEntryCard(
                entry = entry,
                toleranceSeconds = tolerance,
                expanded = expandedId == entry.id,
                onToggleExpand = {
                  expandedId = if (expandedId == entry.id) null else entry.id
                },
                onRequestDeleteLocal =
                  if (entry.source == HistorySource.LOCAL) {
                    { pendingDeleteEntry = entry }
                  } else null,
              )
            }
            if (filtered.size > visibleCount) {
              TextButton(
                onClick = { visibleCount += 20 },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("history_show_more_button"),
              ) {
                Text(context.getString(R.string.history_show_more, filtered.size - visibleCount))
              }
            }

          }

          if (visibleLocal.isNotEmpty()) {
            TextButton(
              onClick = { confirmClearLocal = true },
              modifier = Modifier.heightIn(min = 48.dp).testTag("history_clear_local_button"),
            ) {
              Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp), tint = ext.wine)
              Text(
                text = context.str(R.string.history_clear_local_action),
                style = MaterialTheme.typography.labelMedium,
                color = ext.wine,
                modifier = Modifier.padding(start = 4.dp),
              )
            }
          }

          Text(
            text = context.str(R.string.history_pc_manage_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
          )
      }
  }
}
