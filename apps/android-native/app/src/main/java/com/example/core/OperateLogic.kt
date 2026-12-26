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
    .distinctBy { it.number }
    .sortedBy { it.number }

fun filterCatalog(songs: List<CatalogSong>, query: String): List<CatalogSong> {
  val q = query.trim().lowercase()
  if (q.isEmpty()) return songs
  return songs.filter { it.number.toString().contains(q) || it.title.lowercase().contains(q) }
}

/** number 0 = voltar ao cântico da programação (Sentinela). */
fun openingSongBody(number: Int): JSONObject = JSONObject().put("number", number.coerceAtLeast(0))

/**
 * Cânticos exibíveis da reunião, na ordem editorial: o inicial
 * informado (occurrence 0) primeiro, depois programa e Sentinela.
 * Sem isto o escolhido no fim de semana sumia da aba Mídias (só
 * vivia em meeting.openingSong; songs/watchtower não o contêm) e o
 * passo guiado não achava o que tocar. Espelha o dedupe da timeline
 * do servidor: no meio de semana openingSong repete songs[0]
 * (occurrence 1) e não duplica; Sentinela com o mesmo número do
 * inicial é uma segunda vez de verdade (occurrence distinta) e fica.
 * O servidor grava a escolha sem id/sourceId: normaliza p/ os ids da
 * biblioteca (official-song:0:N / song:0:N), como o painel faz.
 */
fun displaySongs(s: RemoteState): List<RemoteSong> {
  val meeting = s.meeting ?: return emptyList()
  val out = mutableListOf<RemoteSong>()
  meeting.openingSong?.takeIf { it.number > 0 }?.let { opening ->
    out += opening.copy(
      id = opening.id.ifBlank { "official-song:0:${opening.number}" },
      sourceId = opening.sourceId.ifBlank { "song:0:${opening.number}" },
      occurrence = 0,
    )
  }
  for (song in meeting.songs) {
    val dupOfOpening =
      out.firstOrNull()?.let { it.number == song.number && song.occurrence in 0..1 } == true
    if (!dupOfOpening && out.none { it.number == song.number && it.occurrence == song.occurrence }) {
      out += song
    }
  }
  for (song in meeting.watchtowerSongs) {
    if (out.none { it.number == song.number && it.occurrence == song.occurrence }) out += song
  }
  return out
}

/** Escolha local (preview/otimista): number 0 limpa, >0 vira o inicial. */
fun applyOpeningSongChoice(s: RemoteState, number: Int): RemoteState {
  val meeting = s.meeting ?: return s
  if (number <= 0) return s.copy(meeting = meeting.copy(openingSong = null))
  val known =
    (listOfNotNull(meeting.openingSong) + meeting.songs + meeting.watchtowerSongs)
      .firstOrNull { it.number == number }
  val song =
    RemoteSong(
      id = "official-song:0:$number",
      sourceId = "song:0:$number",
      number = number,
      occurrence = 0,
      title = known?.title.orEmpty(),
      url = known?.url.orEmpty(),
      videoUrl = known?.videoUrl.orEmpty(),
      poster = known?.poster.orEmpty(),
      durationSeconds = known?.durationSeconds ?: 0,
      raw = known?.raw ?: JSONObject(),
    )
  return s.copy(meeting = meeting.copy(openingSong = song))
}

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

/**
 * Item é o que está no ar? Identidade não-vazia: `sourceId`/`id`
 * vazios dos dois lados casavam qualquer pré-selecionada com a mídia
 * no ar (bloco 25: título "oculto" no app, visível no overlay).
 */
fun mediaItemMatchesOnAir(videoSourceId: String, item: RemoteMediaItem): Boolean =
  videoSourceId.isNotBlank() &&
    (videoSourceId == item.id || videoSourceId == item.sourceId)

/**
 * Verdade do overlay p/ o título: vale a imagem NO AR, não a
 * pré-selecionada. Pré-selecionar outra mídia não apaga o título que
 * continua na tela — selo/botão têm de dizer "visível" (bloco 25).
 * Espelha o overlay: só imagem com texto mostra o lower third.
 */
fun mediaTitleVisibleOnAir(anyOnAir: Boolean, video: RemoteVideo): Boolean =
  anyOnAir && video.mediaType == "image" && video.showTitle &&
    (video.title.isNotBlank() || video.description.isNotBlank())

/** O que o toque no botão de título faz — sempre o que o rótulo diz. */
enum class MediaTitleToggleAction {
  /** Título visível no ar (de qualquer imagem): toque oculta esse. */
  HIDE_ON_AIR,
  /** Selecionada fora do ar: entra já com título (play atômico). */
  PLAY_WITH_TITLE,
  /** Imagem no ar em sessão otimista: guarda o desejo, sem POST
   * com sessão `preview-*` (o servidor descarta em silêncio e o
   * otimista divergia do overlay). Aplica na sessão real. Vale
   * também com OUTRA mídia pré-selecionada e o título da que está
   * no ar visível: o toque oculta esse título, não posta
   * `preview-*` nem põe a pré-selecionada no ar. */
  QUEUE_FOR_REAL_SESSION,
  /** Selecionada no ar, sessão real: setTitle direto. */
  SET_TITLE,
}

fun mediaTitleToggleAction(
  itemOnAir: Boolean,
  titleVisibleOnAir: Boolean,
  sessionId: String,
  // Já há desejo pendente p/ a imagem no ar (rótulo mostra o
  // desejo, ex. "oculto"): tocar de novo alterna o desejo, nunca
  // vira play da pré-selecionada.
  pendingTitleForOnAir: Boolean = false,
): MediaTitleToggleAction =
  when {
    // Sessão otimista (play ainda em voo): nenhum setTitle pousa —
    // o desejo (mostrar ou ocultar) espera a sessão real.
    sessionId.startsWith("preview-") &&
      (itemOnAir || titleVisibleOnAir || pendingTitleForOnAir) ->
      MediaTitleToggleAction.QUEUE_FOR_REAL_SESSION
    titleVisibleOnAir -> MediaTitleToggleAction.HIDE_ON_AIR
    !itemOnAir -> MediaTitleToggleAction.PLAY_WITH_TITLE
    else -> MediaTitleToggleAction.SET_TITLE
  }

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

// ---- Filtro por tipo de mídia (Todas | Vídeos | Imagens) -----------------

enum class MediaTypeFilter { ALL, VIDEO, IMAGE }

fun filterMediaByType(
  items: List<RemoteMediaItem>,
  filter: MediaTypeFilter,
): List<RemoteMediaItem> =
  when (filter) {
    MediaTypeFilter.ALL -> items
    MediaTypeFilter.VIDEO -> items.filter { !it.isImage }
    MediaTypeFilter.IMAGE -> items.filter { it.isImage }
  }

// ---- Partes: exibição rápida + editor (add/update/delete) ----------------

fun partIsImageActive(s: RemoteState, part: RemotePart?): Boolean {
  if (part == null || !part.hasVisualImage) return false
  return part.display.image && part.id !in s.settings.partImageHiddenIds
}

fun partIsStudyActive(s: RemoteState, part: RemotePart?): Boolean {
  if (part == null || !part.hasStudyContent) return false
  return part.display.study && part.id in s.settings.partStudyDetailsIds
}

fun partIsQrActive(s: RemoteState, part: RemotePart?): Boolean {
  if (part == null || !s.settings.qrInPartEnabled) return false
  val written = if (s.language.lowercase().startsWith("en")) "E" else "T"
  val res = resourceForPart(part, written) ?: return false
  // QR só manual nas opções: id em partQrIds (padrão nenhum).
  return res.url.isNotBlank() && part.id in s.settings.partQrIds
}

fun partDisplayToggleBody(
  part: RemotePart,
  title: Boolean = part.display.title,
  duration: Boolean = part.display.duration,
  detail: Boolean = part.display.detail,
  image: Boolean = part.display.image,
  qr: Boolean = part.display.qr,
  study: Boolean = part.display.study,
): JSONObject =
  JSONObject().apply {
    put("action", "update")
    put("id", part.id)
    put("section", part.section)
    put("title", part.title)
    put("duration", part.durationLabel)
    put("detail", part.detail)
    put(
      "display",
      JSONObject()
        .put("title", title)
        .put("duration", duration)
        .put("detail", detail)
        .put("image", image)
        .put("qr", qr)
        .put("study", study),
    )
  }

fun partProgramAddBody(
  section: String,
  title: String,
  duration: String,
  detail: String,
  imageUrl: String = "",
  display: RemotePartDisplay = RemotePartDisplay(),
  studyBook: String = "",
  studyContext: String = "",
  studyTitle: String = "",
  qrTitle: String = "",
  qrUrl: String = "",
  qrSubtitle: String = "",
  qrCaption: String = "",
): JSONObject =
  JSONObject().apply {
    put("action", "add")
    put("section", section.trim().ifEmpty { "PROGRAMA" })
    put("title", title.trim())
    put("duration", duration.trim())
    put("detail", detail.trim())
    if (imageUrl.trim().isNotEmpty()) put("imageUrl", imageUrl.trim())
    put(
      "display",
      JSONObject()
        .put("title", display.title)
        .put("duration", display.duration)
        .put("detail", display.detail)
        .put("image", display.image)
        .put("qr", display.qr)
        .put("study", display.study),
    )
    if (studyBook.isNotBlank() || studyContext.isNotBlank() || studyTitle.isNotBlank()) {
      put(
        "study",
        JSONObject()
          .put("book", studyBook.trim())
          .put("context", studyContext.trim())
          .put("title", studyTitle.trim()),
      )
    }
    if (qrUrl.isNotBlank() || qrTitle.isNotBlank()) {
      put(
        "qr",
        JSONObject()
          .put("title", qrTitle.trim())
          .put("url", qrUrl.trim())
          .put("subtitle", qrSubtitle.trim())
          .put("caption", qrCaption.trim())
          .put("custom", qrUrl.trim().isNotEmpty()),
      )
    }
  }

fun partProgramUpdateBody(
  id: String,
  section: String,
  title: String,
  duration: String,
  detail: String,
  imageUrl: String = "",
  display: RemotePartDisplay = RemotePartDisplay(),
  studyBook: String = "",
  studyContext: String = "",
  studyTitle: String = "",
  qrTitle: String = "",
  qrUrl: String = "",
  qrSubtitle: String = "",
  qrCaption: String = "",
  qrCustom: Boolean = false,
): JSONObject =
  JSONObject().apply {
    put("action", "update")
    put("id", id)
    put("section", section.trim().ifEmpty { "PROGRAMA" })
    put("title", title.trim())
    put("duration", duration.trim())
    put("detail", detail.trim())
    if (imageUrl.trim().isNotEmpty()) put("imageUrl", imageUrl.trim())
    put(
      "display",
      JSONObject()
        .put("title", display.title)
        .put("duration", display.duration)
        .put("detail", display.detail)
        .put("image", display.image)
        .put("qr", display.qr)
        .put("study", display.study),
    )
    put(
      "study",
      JSONObject()
        .put("book", studyBook.trim())
        .put("context", studyContext.trim())
        .put("title", studyTitle.trim()),
    )
    put(
      "qr",
      JSONObject()
        .put("title", qrTitle.trim())
        .put("url", qrUrl.trim())
        .put("subtitle", qrSubtitle.trim())
        .put("caption", qrCaption.trim())
        .put("custom", qrCustom || qrUrl.trim().isNotEmpty()),
    )
  }

fun partProgramDeleteBody(id: String): JSONObject =
  JSONObject().put("action", "delete").put("id", id)

// ---- QR standalone + recursos da semana -----------------------------------

data class QrResourceOption(
  val id: String,
  val partId: String = "",
  val materialIndex: Int = 0,
  val label: String = "",
  val title: String,
  val subtitle: String = "",
  val url: String,
  val caption: String = "",
  val isCustom: Boolean = false,
)

fun resourceForPart(part: RemotePart, writtenLocale: String = "T"): QrResourceOption? {
  val rawUrl = part.resourceUrl.trim()
  if (rawUrl.startsWith("http://", ignoreCase = true) || rawUrl.startsWith("https://", ignoreCase = true)) {
    return QrResourceOption(
      id = part.id,
      partId = part.id,
      materialIndex = 0,
      label = part.resourceLabel.ifBlank { "Material para leitura" },
      title = part.resourceTitle.ifBlank { part.title },
      subtitle = part.resourceSubtitle,
      url = rawUrl,
      caption = part.resourceCaption.ifBlank { "Leia no site" },
      isCustom = part.resourceCustom,
    )
  }
  val docId = part.study.documentId.trim()
  if (docId.isNotEmpty() && docId.all { it.isDigit() }) {
    val sub = listOf(part.study.chapter, part.study.subject, part.study.title)
      .filter { it.isNotBlank() }
      .joinToString(" · ")
    return QrResourceOption(
      id = part.id,
      partId = part.id,
      materialIndex = 0,
      label = "Material para leitura",
      title = part.study.book.ifBlank { part.title },
      subtitle = sub,
      url = "https://www.jw.org/finder?srcid=jwlshare&wtlocale=$writtenLocale&prefer=lang&docid=$docId",
      caption = "Leia no site",
      isCustom = false,
    )
  }
  return null
}

fun resourcesForPart(part: RemotePart, writtenLocale: String = "T"): List<QrResourceOption> {
  val materials = part.study.materials.mapIndexedNotNull { idx, mat ->
    val docId = mat.documentId.trim()
    if (docId.isEmpty() || !docId.all { it.isDigit() }) return@mapIndexedNotNull null
    val sub = listOf(mat.chapter, mat.subject, mat.title)
      .filter { it.isNotBlank() }
      .joinToString(" · ")
    QrResourceOption(
      id = if (idx == 0) part.id else "${part.id}::study-$idx",
      partId = part.id,
      materialIndex = idx,
      label = "Material para leitura",
      title = mat.book.ifBlank { part.study.book }.ifBlank { part.title },
      subtitle = sub,
      url = "https://www.jw.org/finder?srcid=jwlshare&wtlocale=$writtenLocale&prefer=lang&docid=$docId",
      caption = "Leia no site",
      isCustom = false,
    )
  }
  if (materials.isNotEmpty()) return materials
  return listOfNotNull(resourceForPart(part, writtenLocale))
}

fun recognizedResources(s: RemoteState): List<QrResourceOption> {
  val lang = s.language.ifBlank { s.settings.sourceLanguage }.lowercase()
  val written = if (lang.startsWith("en")) "E" else "T"
  return s.meeting?.program.orEmpty().flatMap { resourcesForPart(it, written) }
}

fun availableQrResources(s: RemoteState): List<QrResourceOption> {
  val rec = recognizedResources(s)
  val custom = s.settings.qrCustomItems.map { item ->
    QrResourceOption(
      id = item.id,
      label = item.label.ifBlank { "Material para leitura" },
      title = item.title,
      subtitle = item.subtitle,
      url = item.url,
      caption = item.caption.ifBlank { "Leia no site" },
      isCustom = true,
    )
  }
  val filtered = if (s.settings.qrSelectionMode == "selected") {
    val selectedIds = s.settings.qrPartIds.toSet()
    rec.filter { it.id in selectedIds || (it.partId.isNotEmpty() && it.partId in selectedIds) }
  } else {
    rec
  }
  return filtered + custom
}

fun overlayResourceBody(
  resource: QrResourceOption?,
  simpleDisplay: Boolean = false,
  selectedPartId: String = "",
): JSONObject =
  JSONObject().put(
    "overlay",
    JSONObject().apply {
      if (resource != null && resource.partId.isNotEmpty() && resource.partId == selectedPartId) {
        put("studyMaterialIndex", resource.materialIndex.coerceAtLeast(0))
      }
      put(
        "resource",
        if (resource == null) {
          JSONObject()
            .put("label", "")
            .put("title", "")
            .put("subtitle", "")
            .put("url", "")
            .put("caption", "")
        } else {
          JSONObject()
            .put("label", if (simpleDisplay) "" else resource.label)
            .put("title", resource.title)
            .put("subtitle", if (simpleDisplay) "" else resource.subtitle)
            .put("url", resource.url)
            .put("caption", if (simpleDisplay) "" else resource.caption)
        },
      )
    },
  )

/**
 * QR no ar num POST só (bloco 28): /api/state é localhost-only, então
 * o resource viaja no corpo da ação qr e o servidor grava + exibe
 * atomicamente (pré-definido da semana e custom).
 */
fun qrActionBody(
  resource: QrResourceOption?,
  simpleDisplay: Boolean = false,
  selectedPartId: String = "",
): JSONObject {
  val overlay = overlayResourceBody(resource, simpleDisplay, selectedPartId).getJSONObject("overlay")
  return JSONObject().apply {
    put("action", "qr")
    put("resource", overlay.getJSONObject("resource"))
    if (overlay.has("studyMaterialIndex")) put("studyMaterialIndex", overlay.getInt("studyMaterialIndex"))
  }
}

fun qrCustomItemsSettingsBody(items: List<QrCustomItem>): JSONObject =
  JSONObject().put(
    "settings",
    JSONObject().put(
      "qrCustomItems",
      org.json.JSONArray().apply {
        items.forEach { item ->
          put(
            JSONObject()
              .put("id", item.id)
              .put("label", item.label)
              .put("title", item.title)
              .put("subtitle", item.subtitle)
              .put("url", item.url)
              .put("caption", item.caption),
          )
        }
      },
    ),
  )

// ---- Ajustes ao vivo do painel + tipo de reunião --------------------------

fun liveSettingsBody(block: JSONObject.() -> Unit): JSONObject =
  JSONObject().put("settings", JSONObject().apply(block))

fun meetingTypeBody(mode: String): JSONObject =
  JSONObject().put(
    "mode",
    when (mode) {
      "midweek", "weekend" -> mode
      else -> "auto"
    },
  )

