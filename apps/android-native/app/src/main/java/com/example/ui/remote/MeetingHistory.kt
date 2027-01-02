package com.example.ui.remote

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.example.core.RemoteState
import com.example.core.obj
import com.example.core.objects
import com.example.core.str
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.text.Normalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject

internal enum class HistorySource {
  SERVER,
  LOCAL,
}

internal enum class PacingTone {
  ON_TRACK,
  AHEAD,
  BEHIND,
  UNKNOWN,
}

internal data class MeetingHistoryItem(
  val title: String,
  val plannedSeconds: Int,
  val actualSeconds: Int,
  val completed: Boolean,
)

internal data class MeetingHistoryEntry(
  val id: String,
  val profileId: String,
  val profileName: String,
  val date: String,
  val dateRange: String,
  val week: Int,
  val year: Int,
  val plannedSeconds: Int,
  val actualSeconds: Int,
  val completedCount: Int,
  val totalCount: Int,
  val items: List<MeetingHistoryItem>,
  val source: HistorySource,
  val host: String = "",
)

internal data class PacingDeltaSummary(
  val deltaSeconds: Int,
  val tone: PacingTone,
)

internal data class MeetingHistoryAggregate(
  val totalMeetings: Int,
  val measuredMeetings: Int,
  val averageDeltaSeconds: Int,
  val averageTone: PacingTone,
  val onTrackCount: Int,
  val aheadCount: Int,
  val behindCount: Int,
)

private const val MAX_LOCAL_HISTORY_ENTRIES = 40
private const val HISTORY_PREFS_NAME = "meeting_history_cache"
private const val HISTORY_PREFS_KEY = "entries_json"
private const val HISTORY_TOMBSTONES_KEY = "deleted_ids_json"
private const val HISTORY_SEEN_SERVER_KEY = "seen_server_ids_json"
private val HISTORY_STORE_LOCK = Any()

/** Busca local sem acentos/caixa (mesmo critério das listas do painel). */
internal fun normalizeSearchText(raw: String): String =
  Normalizer.normalize(raw, Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "")
    .lowercase(Locale.ROOT)
    .replace(Regex("[^a-z0-9]+"), " ")
    .trim()

internal fun computePacingDelta(
  plannedSeconds: Int,
  actualSeconds: Int,
  toleranceSeconds: Int = 30,
): PacingDeltaSummary {
  if (plannedSeconds <= 0 || actualSeconds <= 0) {
    return PacingDeltaSummary(deltaSeconds = 0, tone = PacingTone.UNKNOWN)
  }
  val delta = actualSeconds - plannedSeconds
  val tol = toleranceSeconds.coerceAtLeast(0)
  val tone =
    when {
      abs(delta) <= tol -> PacingTone.ON_TRACK
      delta < 0 -> PacingTone.AHEAD
      else -> PacingTone.BEHIND
    }
  return PacingDeltaSummary(deltaSeconds = delta, tone = tone)
}

internal fun computePacingSummary(
  entries: List<MeetingHistoryEntry>,
  toleranceSeconds: Int = 30,
): MeetingHistoryAggregate {
  if (entries.isEmpty()) {
    return MeetingHistoryAggregate(0, 0, 0, PacingTone.UNKNOWN, 0, 0, 0)
  }
  var onTrack = 0
  var ahead = 0
  var behind = 0
  var deltaSum = 0L
  var measured = 0
  entries.forEach { entry ->
    val summary = computePacingDelta(entry.plannedSeconds, entry.actualSeconds, toleranceSeconds)
    if (summary.tone != PacingTone.UNKNOWN) {
      measured += 1
      deltaSum += summary.deltaSeconds
      when (summary.tone) {
        PacingTone.ON_TRACK -> onTrack += 1
        PacingTone.AHEAD -> ahead += 1
        PacingTone.BEHIND -> behind += 1
        PacingTone.UNKNOWN -> Unit
      }
    }
  }
  val avg = if (measured > 0) (deltaSum.toDouble() / measured.toDouble()).roundToInt() else 0
  val avgTone =
    when {
      measured == 0 -> PacingTone.UNKNOWN
      abs(avg) <= toleranceSeconds.coerceAtLeast(0) -> PacingTone.ON_TRACK
      avg < 0 -> PacingTone.AHEAD
      else -> PacingTone.BEHIND
    }
  return MeetingHistoryAggregate(
    totalMeetings = entries.size,
    measuredMeetings = measured,
    averageDeltaSeconds = avg,
    averageTone = avgTone,
    onTrackCount = onTrack,
    aheadCount = ahead,
    behindCount = behind,
  )
}

internal fun formatCompactDuration(seconds: Int): String {
  val safe = seconds.coerceAtLeast(0)
  val h = safe / 3600
  val m = (safe % 3600) / 60
  val s = safe % 60
  return when {
    h > 0 && m > 0 -> "${h}h ${m}m"
    h > 0 -> "${h}h"
    m > 0 && s > 0 -> "${m}m ${s}s"
    m > 0 -> "${m}m"
    else -> "${s}s"
  }
}

internal fun formatSignedDelta(deltaSeconds: Int): String {
  val sign = if (deltaSeconds > 0) "+" else if (deltaSeconds < 0) "−" else "±"
  return "$sign${formatCompactDuration(abs(deltaSeconds))}"
}

internal data class PacingTrendPoint(
  val id: String,
  val label: String,
  val deltaSeconds: Int,
  val normalizedRatio: Float,
  val tone: PacingTone,
  val toleranceRatio: Float = 0.25f,
)

internal data class HistoryExportLabels(
  val title: String,
  val congregationPrefix: String,
  val averageLabel: String,
  val meetingsCount: (Int) -> String,
  val aheadLabel: String,
  val onTrackLabel: String,
  val behindLabel: String,
  val unknownLabel: String,
  val weekPrefix: String,
  val recentHeader: String,
)

/**
 * Constrói até [maxPoints] pontos recentes em ordem cronológica (mais antigo → mais recente)
 * para o gráfico nativo de evolução do ritmo.
 */
internal fun buildPacingTrendPoints(
  entries: List<MeetingHistoryEntry>,
  toleranceSeconds: Int = 30,
  weekPrefix: String = "S",
  maxPoints: Int = 6,
): List<PacingTrendPoint> {
  if (entries.isEmpty() || maxPoints <= 0) return emptyList()
  val measured =
    entries
      .mapNotNull { entry ->
        val delta = computePacingDelta(entry.plannedSeconds, entry.actualSeconds, toleranceSeconds)
        if (delta.tone == PacingTone.UNKNOWN) null else entry to delta
      }
      .take(maxPoints)
      .reversed()
  if (measured.isEmpty()) return emptyList()
  val maxAbs =
    maxOf(
      (toleranceSeconds.coerceAtLeast(15) * 2),
      measured.maxOf { abs(it.second.deltaSeconds) },
    ).toFloat()
  return measured.map { (entry, delta) ->
    val shortLabel =
      when {
        entry.week > 0 -> "$weekPrefix${entry.week.toString().padStart(2, '0')}"
        entry.date.length >= 10 -> "${entry.date.substring(8, 10)}/${entry.date.substring(5, 7)}"
        entry.dateRange.isNotBlank() -> entry.dateRange.take(6)
        else -> "—"
      }
    PacingTrendPoint(
      id = entry.id,
      label = shortLabel,
      deltaSeconds = delta.deltaSeconds,
      normalizedRatio = (delta.deltaSeconds / maxAbs).coerceIn(-1f, 1f),
      tone = delta.tone,
      toleranceRatio = (toleranceSeconds / maxAbs).coerceIn(0.05f, 1f),
    )
  }
}

/**
 * Gera resumo limpo em texto puro para cópia/compartilhamento (sem tokens, IPs ou segredos).
 */
internal fun buildHistorySummaryText(
  entries: List<MeetingHistoryEntry>,
  summary: MeetingHistoryAggregate,
  congregationLabel: String,
  toleranceSeconds: Int,
  labels: HistoryExportLabels,
  maxRecent: Int = 10,
): String {
  if (entries.isEmpty()) return ""
  val sb = StringBuilder()
  sb.appendLine(labels.title)
  if (congregationLabel.isNotBlank()) {
    sb.appendLine("${labels.congregationPrefix}: $congregationLabel")
  }
  val avgToneLabel =
    when (summary.averageTone) {
      PacingTone.ON_TRACK -> labels.onTrackLabel
      PacingTone.AHEAD -> labels.aheadLabel
      PacingTone.BEHIND -> labels.behindLabel
      PacingTone.UNKNOWN -> labels.unknownLabel
    }
  val avgDelta =
    if (summary.measuredMeetings > 0) formatSignedDelta(summary.averageDeltaSeconds) else "—"
  sb.appendLine("${labels.averageLabel}: $avgDelta ($avgToneLabel) · ${labels.meetingsCount(summary.totalMeetings)}")
  sb.appendLine(
    "${labels.aheadLabel}: ${summary.aheadCount} · ${labels.onTrackLabel}: ${summary.onTrackCount} · ${labels.behindLabel}: ${summary.behindCount}"
  )
  sb.appendLine()
  sb.appendLine(labels.recentHeader)
  entries.take(maxRecent).forEach { entry ->
    val delta = computePacingDelta(entry.plannedSeconds, entry.actualSeconds, toleranceSeconds)
    val label = entry.dateRange.ifBlank { entry.date }.ifBlank {
      if (entry.week > 0) "${labels.weekPrefix}${entry.week}" else "—"
    }
    val status =
      when (delta.tone) {
        PacingTone.ON_TRACK -> "${labels.onTrackLabel} (${formatSignedDelta(delta.deltaSeconds)})"
        PacingTone.AHEAD -> "${labels.aheadLabel} (${formatSignedDelta(delta.deltaSeconds)})"
        PacingTone.BEHIND -> "${labels.behindLabel} (${formatSignedDelta(delta.deltaSeconds)})"
        PacingTone.UNKNOWN -> labels.unknownLabel
      }
    val timing =
      if (entry.plannedSeconds > 0 || entry.actualSeconds > 0) {
        " · ${formatCompactDuration(entry.plannedSeconds)} / ${formatCompactDuration(entry.actualSeconds)}"
      } else {
        ""
      }
    sb.appendLine("• $label — $status$timing")
  }
  return sb.toString().trimEnd()
}

internal enum class HistoryStatusFilter {
  ALL,
  AHEAD,
  ON_TRACK,
  BEHIND,
}

/**
 * Whitelist do filtro salvo no aparelho: só nome exato do enum vale;
 * qualquer outro valor (versão antiga, dado corrompido) volta p/
 * ALL em vez de quebrar ou filtrar errado (bloco 42).
 */
internal fun historyStatusFilterFromSaved(saved: String?): HistoryStatusFilter =
  HistoryStatusFilter.entries.firstOrNull { it.name == saved } ?: HistoryStatusFilter.ALL

internal data class BehindPartInsight(
  val title: String,
  val occurrences: Int,
  val avgOverSeconds: Int,
  val totalOverSeconds: Int,
)

/**
 * Filtra entradas do histórico por perfil, status de ritmo e busca local sem acentos
 * (semana, data, período, congregação ou título de qualquer parte).
 */
internal fun filterHistoryEntries(
  entries: List<MeetingHistoryEntry>,
  profileId: String,
  statusFilter: HistoryStatusFilter,
  query: String,
  toleranceSeconds: Int = 30,
): List<MeetingHistoryEntry> {
  val tokens = normalizeSearchText(query).split(' ').filter { it.isNotEmpty() }
  return entries.filter { entry ->
    if (profileId != "all" && entry.profileId != profileId) return@filter false
    if (statusFilter != HistoryStatusFilter.ALL) {
      val tone = computePacingDelta(entry.plannedSeconds, entry.actualSeconds, toleranceSeconds).tone
      val expected =
        when (statusFilter) {
          HistoryStatusFilter.AHEAD -> PacingTone.AHEAD
          HistoryStatusFilter.ON_TRACK -> PacingTone.ON_TRACK
          HistoryStatusFilter.BEHIND -> PacingTone.BEHIND
          HistoryStatusFilter.ALL -> tone
        }
      if (tone != expected) return@filter false
    }
    if (tokens.isNotEmpty()) {
      val haystack =
        normalizeSearchText(
          buildString {
            append(entry.dateRange).append(' ')
            append(entry.date).append(' ')
            append(entry.profileName).append(' ')
            if (entry.week > 0) append("s${entry.week} w${entry.week} ${entry.week} ")
            if (entry.year > 0) append(entry.year).append(' ')
            entry.items.forEach { append(it.title).append(' ') }
          }
        )
      if (!tokens.all { it in haystack }) return@filter false
    }
    true
  }
}

/**
 * Agrega partes medidas que excederam o tempo planejado, ordenadas pelo excesso total.
 */
internal fun computeTopBehindParts(
  entries: List<MeetingHistoryEntry>,
  toleranceSeconds: Int = 30,
  limit: Int = 4,
): List<BehindPartInsight> {
  if (entries.isEmpty() || limit <= 0) return emptyList()
  data class Acc(val title: String, var count: Int = 0, var totalOver: Int = 0)
  val grouped = LinkedHashMap<String, Acc>()
  entries.forEach { entry ->
    entry.items.forEach { item ->
      val title = item.title.trim()
      if (title.isEmpty()) return@forEach
      val delta = computePacingDelta(item.plannedSeconds, item.actualSeconds, toleranceSeconds)
      if (delta.tone == PacingTone.BEHIND && delta.deltaSeconds > 0) {
        val key = normalizeSearchText(title)
        val acc = grouped.getOrPut(key) { Acc(title = title) }
        acc.count += 1
        acc.totalOver += delta.deltaSeconds
      }
    }
  }
  return grouped.values
    .map { acc ->
      BehindPartInsight(
        title = acc.title,
        occurrences = acc.count,
        avgOverSeconds = (acc.totalOver + acc.count / 2) / acc.count,
        totalOverSeconds = acc.totalOver,
      )
    }
    .sortedWith(
      compareByDescending<BehindPartInsight> { it.totalOverSeconds }
        .thenByDescending { it.occurrences }
        .thenBy { it.title }
    )
    .take(limit)
}

internal fun parseHistoryResponseJson(
  json: JSONObject,
  source: HistorySource = HistorySource.SERVER,
): List<MeetingHistoryEntry> {
  val arr = json.optJSONArray("history") ?: return emptyList()
  return buildList {
    for (i in 0 until arr.length()) {
      val obj = arr.optJSONObject(i) ?: continue
      parseHistoryEntry(obj, source)?.let { add(it) }
    }
  }
}

private fun parseHistoryEntry(obj: JSONObject, source: HistorySource): MeetingHistoryEntry? {
  val id = obj.str("id").trim()
  val profileId = obj.str("profileId").trim().ifBlank { "p1" }
  if (id.isEmpty()) return null
  val items =
    obj.objects("items").map { item ->
      MeetingHistoryItem(
        title = item.str("title").trim(),
        plannedSeconds = item.optInt("plannedSeconds", 0).coerceAtLeast(0),
        actualSeconds = item.optInt("actualSeconds", 0).coerceAtLeast(0),
        completed = item.optBoolean("completed", false),
      )
    }
  val entrySource =
    if (source == HistorySource.LOCAL || obj.str("source").equals("local", ignoreCase = true)) {
      HistorySource.LOCAL
    } else {
      HistorySource.SERVER
    }
  return MeetingHistoryEntry(
    id = id,
    profileId = profileId,
    profileName = obj.str("profileName").trim(),
    date = obj.str("date").trim(),
    dateRange = obj.str("dateRange").trim(),
    week = obj.optInt("week", 0).coerceIn(0, 53),
    year = obj.optInt("year", 0).coerceIn(0, 9999),
    plannedSeconds = obj.optInt("plannedSeconds", 0).coerceAtLeast(0),
    actualSeconds = obj.optInt("actualSeconds", 0).coerceAtLeast(0),
    completedCount = obj.optInt("completedCount", 0).coerceAtLeast(0),
    totalCount = obj.optInt("totalCount", items.size).coerceAtLeast(0),
    items = items,
    source = entrySource,
    host = obj.str("host").trim().take(45),
  )
}

internal fun buildLocalHistoryEntry(
  state: RemoteState,
  todayIso: String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()),
  host: String = "",
): MeetingHistoryEntry? {
  val timeline = state.timeline
  // Só reunião concluída de verdade: parcial abandonada/ensaio não
  // vira "reunião" nas médias do histórico.
  if (state.rehearsal || timeline.phase != "complete") return null
  if (timeline.completedItemIds.isEmpty()) return null
  val meeting = state.meeting
  val profileId = state.activeProfileId.ifBlank { "p1" }
  val profileName = state.activeProfile?.name.orEmpty()
  val year = meeting?.year ?: 0
  val week = meeting?.week ?: 0
  val session = timeline.sessionId.trim()
  val id =
    if (session.isNotEmpty()) "$profileId-$session"
    else "$profileId-$year-W${week.toString().padStart(2, '0')}-$todayIso"
  val actualMap = timeline.raw.obj("actualSecondsByItemId")
  val completedSet = timeline.completedItemIds.toSet()

  val items =
    timeline.schedule
      .filter { it.kind != "placeholder" && it.countsInPacing }
      .map { seg ->
        MeetingHistoryItem(
          title = seg.title.trim(),
          plannedSeconds = seg.durationSeconds.coerceAtLeast(0),
          actualSeconds = actualMap.optInt(seg.id, 0).coerceAtLeast(0),
          completed = seg.id in completedSet,
        )
      }
  if (items.isEmpty() && timeline.completedSeconds <= 0 && timeline.actualCompletedSeconds <= 0) {
    return null
  }
  return MeetingHistoryEntry(
    id = id,
    profileId = profileId,
    profileName = profileName,
    date = todayIso,
    dateRange = meeting?.dateRange.orEmpty(),
    week = week,
    year = year,
    plannedSeconds = timeline.completedSeconds.coerceAtLeast(0),
    actualSeconds = timeline.actualCompletedSeconds.coerceAtLeast(0),
    completedCount = timeline.completedItemIds.size,
    totalCount = items.size.coerceAtLeast(timeline.completedItemIds.size),
    items = items,
    source = HistorySource.LOCAL,
    host = host.trim(),
  )
}

internal fun mergeHistoryEntries(
  serverEntries: List<MeetingHistoryEntry>,
  localEntries: List<MeetingHistoryEntry>,
  maxTotal: Int = 80,
): List<MeetingHistoryEntry> {
  val byId = LinkedHashMap<String, MeetingHistoryEntry>()
  serverEntries.forEach { byId[it.id] = it.copy(source = HistorySource.SERVER) }
  localEntries.forEach { entry ->
    if (!byId.containsKey(entry.id)) {
      byId[entry.id] = entry.copy(source = HistorySource.LOCAL)
    }
  }
  return byId.values
    .sortedWith(
      compareByDescending<MeetingHistoryEntry> { it.date }
        .thenByDescending { it.year }
        .thenByDescending { it.week }
        .thenByDescending { it.completedCount }
    )
    .take(maxTotal)
}

internal fun serializeLocalHistory(entries: List<MeetingHistoryEntry>): String {
  val arr = JSONArray()
  entries.take(MAX_LOCAL_HISTORY_ENTRIES).forEach { entry ->
    val itemsArr = JSONArray()
    entry.items.take(64).forEach { item ->
      itemsArr.put(
        JSONObject()
          .put("title", item.title.take(160))
          .put("plannedSeconds", item.plannedSeconds.coerceAtLeast(0))
          .put("actualSeconds", item.actualSeconds.coerceAtLeast(0))
          .put("completed", item.completed)
      )
    }
    arr.put(
      JSONObject()
        .put("id", entry.id.take(80))
        .put("profileId", entry.profileId.take(40))
        .put("profileName", entry.profileName.take(60))
        .put("date", entry.date.take(10))
        .put("dateRange", entry.dateRange.take(80))
        .put("week", entry.week.coerceIn(0, 53))
        .put("year", entry.year.coerceIn(0, 9999))
        .put("plannedSeconds", entry.plannedSeconds.coerceAtLeast(0))
        .put("actualSeconds", entry.actualSeconds.coerceAtLeast(0))
        .put("completedCount", entry.completedCount.coerceAtLeast(0))
        .put("totalCount", entry.totalCount.coerceAtLeast(0))
        .put("source", "local")
        .put("host", entry.host.take(45))
        .put("items", itemsArr)
    )
  }
  return arr.toString()
}

internal fun parseLocalHistory(raw: String?): List<MeetingHistoryEntry> {
  if (raw.isNullOrBlank()) return emptyList()
  return runCatching {
    val arr = JSONArray(raw)
    buildList {
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        parseHistoryEntry(obj, HistorySource.LOCAL)?.let { add(it) }
      }
    }
  }.getOrDefault(emptyList())
}

internal class LocalMeetingHistoryStore(context: Context) {
  private val prefs =
    context.applicationContext.getSharedPreferences(HISTORY_PREFS_NAME, Context.MODE_PRIVATE)

  fun load(): List<MeetingHistoryEntry> =
    synchronized(HISTORY_STORE_LOCK) { parseLocalHistory(prefs.getString(HISTORY_PREFS_KEY, null)) }

  private fun tombstones(): List<String> =
    runCatching {
      val arr = JSONArray(prefs.getString(HISTORY_TOMBSTONES_KEY, null) ?: "[]")
      buildList { for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let(::add) }
    }.getOrDefault(emptyList())

  private fun save(entries: List<MeetingHistoryEntry>, deletedIds: List<String>, commit: Boolean = false) {
    val edit =
      prefs.edit()
        .putString(HISTORY_PREFS_KEY, serializeLocalHistory(entries))
        .putString(HISTORY_TOMBSTONES_KEY, JSONArray(deletedIds.distinct().take(80)).toString())
    if (commit) edit.commit() else edit.apply()
  }

  private fun loadLocked(): List<MeetingHistoryEntry> =
    parseLocalHistory(prefs.getString(HISTORY_PREFS_KEY, null))

  /**
   * Sincronizou com o PC: cópia local que já foi do servidor e sumiu
   * da resposta foi excluída lá — poda aqui p/ não ressuscitar.
   * Cópia só-local (nunca vista no servidor) fica.
   */
  fun markServerSeen(serverIds: List<String>) {
    synchronized(HISTORY_STORE_LOCK) {
      val seen =
        runCatching {
          val arr = JSONArray(prefs.getString(HISTORY_SEEN_SERVER_KEY, null) ?: "[]")
          buildSet { for (i in 0 until arr.length()) add(arr.optString(i)) }
        }.getOrDefault(emptySet())
      val current = serverIds.toSet()
      val pruned = loadLocked().filterNot { it.id in seen && it.id !in current }
      save(pruned, tombstones())
      prefs.edit()
        .putString(HISTORY_SEEN_SERVER_KEY, JSONArray(serverIds.distinct().take(160)).toString())
        .apply()
    }
  }

  /** Gravação manual (desfazer): volta a valer e limpa a lápide do id. */
  fun upsert(entry: MeetingHistoryEntry) {
    synchronized(HISTORY_STORE_LOCK) {
      val current = loadLocked().filterNot { it.id == entry.id }
      val next = (listOf(entry.copy(source = HistorySource.LOCAL)) + current).take(MAX_LOCAL_HISTORY_ENTRIES)
      save(next, tombstones().filterNot { it == entry.id })
    }
  }

  /**
   * Gravação do observer: cópia que o usuário removeu/limpou neste
   * aparelho não ressuscita no próximo tick da mesma reunião.
   */
  fun upsertObserved(entry: MeetingHistoryEntry): Boolean =
    synchronized(HISTORY_STORE_LOCK) {
      if (entry.id in tombstones()) return@synchronized false
      val current = loadLocked().filterNot { it.id == entry.id }
      val next = (listOf(entry.copy(source = HistorySource.LOCAL)) + current).take(MAX_LOCAL_HISTORY_ENTRIES)
      save(next, tombstones())
      true
    }

  fun delete(id: String) {
    synchronized(HISTORY_STORE_LOCK) {
      save(loadLocked().filterNot { it.id == id }, listOf(id) + tombstones(), commit = true)
    }
  }

  fun clear() {
    synchronized(HISTORY_STORE_LOCK) {
      save(emptyList(), loadLocked().map { it.id } + tombstones(), commit = true)
      prefs.edit().remove(HISTORY_SEEN_SERVER_KEY).apply()
    }
  }
}

/**
 * Observador passivo: grava/atualiza automaticamente o resumo de ritmo no cache
 * local sempre que a linha do tempo tiver partes concluídas (fallback offline e
 * compatibilidade com versões anteriores do servidor).
 */
@Composable
internal fun LocalMeetingHistoryObserver(state: RemoteState?, isPreview: Boolean = false, host: String = "") {
  val context = LocalContext.current
  val store = remember(context) { LocalMeetingHistoryStore(context) }
  val signature =
    remember(
      state?.timeline?.sessionId,
      state?.timeline?.phase,
      state?.timeline?.completedItemIds?.size,
      state?.timeline?.actualCompletedSeconds,
      state?.activeProfileId,
      state?.meeting?.week,
      state?.meeting?.year,
    ) {
      if (state == null) ""
      else "${state.activeProfileId}|${state.meeting?.year ?: 0}-W${state.meeting?.week ?: 0}|${state.timeline.sessionId}|${state.timeline.phase}|${state.timeline.completedItemIds.size}|${state.timeline.actualCompletedSeconds}"
    }

  LaunchedEffect(signature, isPreview, host) {
    // Prévia é estado falso p/ print/teste: nunca grava histórico.
    if (isPreview) return@LaunchedEffect
    val snapshot = state ?: return@LaunchedEffect
    // JSON + SharedPreferences fora da main thread.
    withContext(Dispatchers.IO) {
      val entry = buildLocalHistoryEntry(snapshot, host = host) ?: return@withContext
      store.upsertObserved(entry)
    }
  }
}
