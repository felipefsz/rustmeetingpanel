package com.example.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.IsoFields
import java.util.Locale
import org.json.JSONObject

/**
 * Lógica pura dos editores "operar" (bloco 6), espelho 1:1 do remote.html:
 * escolher semana (+semanas atípicas), cântico inicial do fim de semana e
 * mídia adicionar/editar/excluir. Sem Compose/rede: testável em JVM.
 * Backend já permite operate em /api/refresh, /api/weekend-opening-song e
 * /api/media (auth.rs is_operate_api); settings/upload/update seguem só-PC.
 */

internal val PT_BR: Locale = Locale.forLanguageTag("pt-BR")

// ---- semana ISO (isoWeekOfRemote) ----

/** Textos de semana/marcas: UI injeta os do strings.xml (PT/EN) + locale;
 *  defaults PT mantêm a lógica pura testável em JVM sem Android. */
data class CalendarTexts(
  val weekLabel: (Int, Int, String, String) -> String = { w, y, a, b ->
    "Semana $w de $y · de $a a $b"
  },
  val memorial: (String) -> String = { "Celebração · $it · sem reunião" },
  val convention: (String, String) -> String = { a, b ->
    "Congresso · $a → $b · sem reunião local"
  },
  val assemblyNamed: (String, String) -> String = { name, date ->
    "Assembleia $name · $date · sem reunião local"
  },
  val assembly: (String) -> String = { "Assembleia · $it · sem reunião local" },
  val visitWeek: (String) -> String = { "Visita do viajante · semana de $it" },
)

data class WeekIdentity(val year: Int, val week: Int, val monday: LocalDate) {
  val sunday: LocalDate get() = monday.plusDays(6)
  fun label(texts: CalendarTexts = CalendarTexts(), locale: Locale = PT_BR): String =
    texts.weekLabel(week, year, dateLabel(monday, locale), dateLabel(sunday, locale))
}

fun isoWeekOf(date: LocalDate): WeekIdentity {
  val monday = date.minusDays((date.dayOfWeek.value - DayOfWeek.MONDAY.value).toLong())
  return WeekIdentity(
    year = monday.plusDays(3).get(IsoFields.WEEK_BASED_YEAR),
    week = monday.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR),
    monday = monday,
  )
}

/** Segunda da semana ISO (ano/semana podem ser inválidos: null). */
fun mondayOf(year: Int, week: Int): LocalDate? {
  if (year !in 2000..2100 || week !in 1..53) return null
  // 4 de janeiro sempre cai na semana 1 ISO.
  val jan4 = LocalDate.of(year, 1, 4)
  val firstMonday = jan4.minusDays((jan4.dayOfWeek.value - 1).toLong())
  val monday = firstMonday.plusWeeks((week - 1).toLong())
  val id = isoWeekOf(monday)
  return if (id.year == year && id.week == week) monday else null
}

fun weekIdentity(year: Int, week: Int): WeekIdentity? =
  mondayOf(year, week)?.let { WeekIdentity(year, week, it) }

/** "seg. 14 de dez. de 2026" (PT) / "Mon, Dec 14, 2026" (EN) conforme o app. */
fun dateLabel(date: LocalDate, locale: Locale = PT_BR): String =
  if (locale.language == "pt") {
    date.format(DateTimeFormatter.ofPattern("EEE d 'de' MMM 'de' yyyy", locale))
  } else {
    date.format(DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", locale))
  }

fun parseIsoDate(value: String?): LocalDate? =
  value?.trim()?.takeIf { it.matches(Regex("""\d{4}-\d{2}-\d{2}""")) }
    ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

// ---- marcas atípicas (calendarMarksRemote) ----

/** kind: memorial|convention|assembly|visit|circuit. */
data class CalendarMark(
  val kind: String,
  val date: LocalDate,
  val endDate: LocalDate,
  val label: String,
) {
  /** Assembleia/congresso/Celebração = sem reunião local: pede confirmação. */
  val blocksLocalMeeting: Boolean get() = kind in setOf("memorial", "convention", "assembly")
}

/**
 * Mesmas fontes do remote: /api/calendar (memorialDate+events) + settings
 * manuais ainda futuras + semana da visita. Marca passada não revive.
 */
fun calendarMarks(
  calendar: JSONObject?,
  settings: RemoteSettings,
  visitWeek: String,
  today: LocalDate = LocalDate.now(),
  texts: CalendarTexts = CalendarTexts(),
  locale: Locale = PT_BR,
): List<CalendarMark> {
  val marks = mutableListOf<CalendarMark>()
  fun push(kind: String, date: LocalDate?, end: LocalDate?, label: String) {
    if (date != null) marks += CalendarMark(kind, date, end ?: date, label)
  }
  val cal = calendar?.optJSONObject("calendar") ?: calendar
  val memorialFromCal = parseIsoDate(cal?.str("memorialDate"))
  val memorial = memorialFromCal ?: parseIsoDate(settings.memorialDate)
  if (memorial != null && (memorialFromCal != null || !memorial.isBefore(today))) {
    push("memorial", memorial, memorial, texts.memorial(dateLabel(memorial, locale)))
  }
  val seen = mutableSetOf<String>()
  cal?.objects("events").orEmpty().forEach { event ->
    val date = parseIsoDate(event.str("date")) ?: return@forEach
    val kind = when (event.str("kind")) {
      "convention" -> "convention"
      "assembly" -> "assembly"
      else -> "circuit"
    }
    seen += "$kind:$date"
    val end = parseIsoDate(event.str("endDate"))
    when (kind) {
      "convention" -> {
        val e = end ?: date.plusDays(2)
        push(kind, date, e, texts.convention(dateLabel(date, locale), dateLabel(e, locale)))
      }
      "assembly" -> push(
        kind, date, end,
        if (event.str("label").isBlank()) texts.assembly(dateLabel(date, locale))
        else texts.assemblyNamed(event.str("label"), dateLabel(date, locale)),
      )
      else -> push(
        kind, date, end,
        listOf(event.str("label").ifBlank { event.str("kind") }, dateLabel(date, locale))
          .filter { it.isNotBlank() }.joinToString(" · "),
      )
    }
  }
  parseIsoDate(settings.conventionDate)?.let { date ->
    val end = date.plusDays(2)
    if ("convention:$date" !in seen && !end.isBefore(today)) {
      push("convention", date, end,
        texts.convention(dateLabel(date, locale), dateLabel(end, locale)))
    }
  }
  parseIsoDate(settings.assemblyDate)?.let { date ->
    if ("assembly:$date" !in seen && !date.isBefore(today)) {
      push("assembly", date, date, texts.assembly(dateLabel(date, locale)))
    }
  }
  val visit = settings.circuitVisitWeek.ifBlank { visitWeek }
  Regex("""^(\d{4})-W(\d{2})$""").matchEntire(visit.trim())?.let { m ->
    val monday = mondayOf(m.groupValues[1].toInt(), m.groupValues[2].toInt())
    if (monday != null && !monday.plusDays(6).isBefore(today)) {
      push("visit", monday, monday.plusDays(6),
        texts.visitWeek(dateLabel(monday, locale)))
    }
  }
  return marks
}

/** Marcas que travam a semana (specialMarksInWeekRemote). */
fun specialMarksInWeek(marks: List<CalendarMark>, identity: WeekIdentity): List<CalendarMark> =
  marks.filter { it.blocksLocalMeeting }
    .filter { !it.endDate.isBefore(identity.monday) && !it.date.isAfter(identity.sunday) }

/** weekLoadLiveRemote: trocar de semana no meio da reunião pede confirmação. */
fun weekLoadIsLive(s: RemoteState, identity: WeekIdentity): Boolean {
  val meeting = s.meeting ?: return false
  if (meeting.year == 0 || (meeting.year == identity.year && meeting.week == identity.week)) {
    return false
  }
  return s.timeline.phase in setOf("running", "media", "waiting") || s.overlay.video.playing
}

/** Payload /api/refresh do seletor (force revalida a fonte, igual painel). */
fun refreshWeekBody(identity: WeekIdentity, confirmLive: Boolean): JSONObject =
  JSONObject().apply {
    put("year", identity.year)
    put("week", identity.week)
    put("force", true)
    if (confirmLive) put("confirmLive", true)
  }

/** "Atualizar agora": semana carregada, não a de hoje. */
fun refreshCurrentBody(s: RemoteState): JSONObject =
  JSONObject().apply {
    val m = s.meeting
    if (m != null && m.year > 0 && m.week > 0) {
      put("year", m.year)
      put("week", m.week)
    }
  }

// ---- cântico inicial do fim de semana ----

/** meetingIsWeekend do remote (tipo ou Sentinela sem seções de meio de semana). */
fun meetingIsWeekend(s: RemoteState): Boolean {
  val m = s.meeting ?: return false
  if (m.type == "weekend") return true
  val midweekSections = setOf("treasures", "ministry", "life")
  return m.watchtowerSongs.isNotEmpty() && m.program.none { it.sectionKey in midweekSections }
}

/** Cântico da Sentinela que valeria sem a escolha informada (1º da lista). */
fun watchtowerOpeningSong(s: RemoteState): RemoteSong? =
  s.meeting?.watchtowerSongs?.firstOrNull()

data class CatalogSong(val number: Int, val title: String)

fun parseSongCatalog(json: JSONObject?): List<CatalogSong> =
  json?.objects("songs").orEmpty()
    .map { CatalogSong(it.int("number"), it.str("title")) }
    .filter { it.number > 0 }

fun filterCatalog(songs: List<CatalogSong>, query: String): List<CatalogSong> {
  val q = query.trim().lowercase()
  if (q.isEmpty()) return songs
  return songs.filter { it.number.toString().contains(q) || it.title.lowercase().contains(q) }
}

/** number 0 = voltar ao cântico da programação (Sentinela). */
fun openingSongBody(number: Int): JSONObject = JSONObject().put("number", number.coerceAtLeast(0))

// ---- mídia adicionar/editar/excluir ----

/** Campos de contexto: omitir zera no servidor (MEDIA_CONTEXT_FIELDS). */
val MEDIA_CONTEXT_FIELDS = listOf(
  "sourceOrder", "partId", "materialId", "documentId", "paragraph",
  "referenceText", "description", "groupTitle", "collectionTitle",
  "meetingType", "sectionKey", "sectionTitle", "partNumber", "partTitle",
  "publicationTitle", "bookTitle", "materialTitle", "materialKind",
  "materialIndex", "groupId", "groupOrder", "caption", "paragraphId",
  "sourcePosition", "displayOrder", "occurrence", "role", "number",
  "editorialOrder", "duration", "sourceUrl", "canonicalUrl", "resolvedAt",
  "resolverVersion",
)

/**
 * Payload /api/media save igual ao remote/painel. Editar oficial cria cópia
 * (id vazio + sourceId preservado); editar cópia/manual mantém o id.
 */
fun mediaSaveBody(
  edited: RemoteMediaItem?,
  title: String,
  type: String,
  url: String,
  poster: String,
): JSONObject =
  JSONObject().apply {
    put("action", "save")
    put("id", if (edited == null || edited.official) "" else edited.id)
    put("sourceId", edited?.sourceId.orEmpty())
    put("source", edited?.raw?.str("source")?.ifBlank { "manual" } ?: "manual")
    put("type", if (type == "image") "image" else "video")
    edited?.raw?.opt("sortOrder")?.takeIf { it != JSONObject.NULL }?.let { put("sortOrder", it) }
    put("title", title.trim())
    put("url", url.trim())
    put("poster", poster.trim())
    if (edited != null) {
      MEDIA_CONTEXT_FIELDS.forEach { field ->
        val value = edited.raw.opt(field)
        if (value != null && value != JSONObject.NULL) put(field, value)
      }
    }
  }

/** Oficial não se exclui (delete seria no-op); excluir a cópia volta o oficial. */
fun mediaCanDelete(item: RemoteMediaItem?): Boolean = item != null && !item.official

fun mediaDeleteBody(item: RemoteMediaItem): JSONObject =
  JSONObject().put("action", "delete").put("id", item.id)

/** Grupo da visão geral (mediaGroupOf). */
fun mediaGroupOf(item: RemoteMediaItem, mediaFallback: String = "Mídias"): String =
  item.raw.str("groupTitle").ifBlank { item.raw.str("sectionTitle") }
    .ifBlank { item.partTitle }.ifBlank { mediaFallback }

/** Seleção pós-save segue a cópia (sourceId), senão id, senão URL. */
fun findSavedMedia(
  items: List<RemoteMediaItem>,
  edited: RemoteMediaItem?,
  savedUrl: String,
): RemoteMediaItem? =
  items.firstOrNull { edited != null && edited.sourceId.isNotEmpty() && it.sourceId == edited.sourceId }
    ?: items.firstOrNull { edited != null && edited.id.isNotEmpty() && it.id == edited.id }
    ?: items.lastOrNull { it.playUrl == savedUrl }
