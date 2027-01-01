package com.example.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * Modelos do remote nativo, parse tolerante do `GET /api/state` (e do evento
 * SSE `state`, mesmo shape). Dois shapes reais do servidor Rust:
 * - operate/loopback: state completo (src/store.rs `default_state`);
 * - view (só-ver): projeção reduzida (`view_projection`): sem `settings`,
 *   sem `mediaItems`, sem `operation.timeline`, programa/mídia enxutos.
 * Campo ausente/divergente vira default — nunca lança. Todo modelo guarda
 * `raw` (o JSONObject original) p/ a UI 1:1 alcançar campo não modelado
 * sem novo parse.
 */

enum class RemoteRole {
  OPERATE,
  VIEW,
  UNKNOWN;

  val canOperate: Boolean
    get() = this == OPERATE

  companion object {
    fun parse(value: String?): RemoteRole =
      when (value?.trim()?.lowercase()) {
        "operate" -> OPERATE
        "view" -> VIEW
        else -> UNKNOWN
      }
  }
}

/** Papel da sessão: resposta de `POST /api/pair/claim` e `GET /api/session`. */
data class RemoteSession(
  val role: RemoteRole,
  val local: Boolean = false,
  val name: String = "",
  val deviceId: String = "",
  /** Unix em SEGUNDOS (pairing.rs); null = sem expiração (local). */
  val expiresAtEpochSec: Long? = null,
  val raw: JSONObject = JSONObject(),
) {
  val canOperate: Boolean
    get() = local || role.canOperate

  companion object {
    fun parse(json: JSONObject): RemoteSession =
      RemoteSession(
        role = RemoteRole.parse(json.str("role")),
        local = json.bool("local"),
        name = json.str("name"),
        deviceId = json.str("deviceId"),
        expiresAtEpochSec =
          json.longOrNull("sessionExpiresAt")?.let { if (it > 1_000_000_000_000L) it / 1000 else it },
        raw = json,
      )
  }
}

data class RemoteProfile(
  val id: String,
  val name: String,
  val color: String,
  val congregationName: String,
  val raw: JSONObject,
)

data class RemotePartDisplay(
  val title: Boolean = true,
  val duration: Boolean = true,
  val detail: Boolean = true,
  val image: Boolean = true,
  val qr: Boolean = false,
  val study: Boolean = true,
)

data class RemoteStudyMaterial(
  val book: String = "",
  val chapter: String = "",
  val subject: String = "",
  val title: String = "",
  val documentId: String = "",
  val imagePath: String = "",
)

data class RemotePartStudy(
  val book: String = "",
  val chapter: String = "",
  val subject: String = "",
  val title: String = "",
  val documentId: String = "",
  val imagePath: String = "",
  val materials: List<RemoteStudyMaterial> = emptyList(),
)

data class RemotePart(
  val id: String,
  val number: Int,
  val title: String,
  val section: String,
  val sectionKey: String,
  /** Como veio ("30 min"); [durationSeconds] é o parse (regra de timeline.rs). */
  val durationLabel: String,
  val durationSeconds: Int,
  val detail: String,
  val imagePath: String,
  val imageSourceUrl: String = "",
  val videoUrl: String,
  val videoPoster: String,
  val editorialOrder: Double,
  val display: RemotePartDisplay = RemotePartDisplay(),
  val study: RemotePartStudy = RemotePartStudy(),
  val resourceCustom: Boolean = false,
  val resourceLabel: String = "",
  val resourceTitle: String = "",
  val resourceSubtitle: String = "",
  val resourceUrl: String = "",
  val resourceCaption: String = "",
  val raw: JSONObject,
) {
  val hasVisualImage: Boolean
    get() = imagePath.isNotBlank() || study.imagePath.isNotBlank()

  val hasStudyContent: Boolean
    get() = study.title.isNotBlank() || study.book.isNotBlank() || study.subject.isNotBlank()
}

data class RemoteSong(
  val id: String,
  val sourceId: String,
  val number: Int,
  val occurrence: Int,
  val title: String,
  val url: String,
  val videoUrl: String,
  val poster: String,
  val durationSeconds: Int,
  val raw: JSONObject,
)

/** Item de `meeting.mediaLibrary` (oficial) ou `mediaItems` (custom/cópia). */
data class RemoteMediaItem(
  val id: String,
  val sourceId: String,
  val title: String,
  val name: String,
  val partTitle: String,
  val partId: String,
  val sectionKey: String,
  val role: String,
  val type: String,
  val url: String,
  val videoUrl: String,
  val poster: String,
  val durationSeconds: Int,
  val number: Int,
  val occurrence: Int,
  val available: Boolean,
  val official: Boolean,
  val sortOrder: Double,
  val sourceOrder: Double,
  val scope: String,
  val meetingType: String,
  val profileId: String,
  val raw: JSONObject,
) {
  val isImage: Boolean
    get() = type == "image"
  val isSong: Boolean
    get() = role.lowercase().let { "song" in it || "cantico" in it || "cântico" in it }
  /** URL exibível (remote.html: `item.url || item.videoUrl`). */
  val playUrl: String
    get() = url.ifEmpty { videoUrl }
  val key: String
    get() = id.ifEmpty { sourceId }.ifEmpty { playUrl }
}

/** Paleta viva da publicação/semana (servidor: publication.theme, amostrado da capa). */
data class RemotePublicationTheme(
  val title: String = "", val line: String = "", val accent: String = "",
  val meta: String = "", val soft: String = "", val muted: String = "",
  val ink: String = "", val lineSoft: String = "", val accentSoft: String = "",
)

data class RemoteMeeting(
  /** "midweek" | "weekend" | "" (sem reunião carregada). */
  val type: String,
  val year: Int,
  val week: Int,
  val dateRange: String,
  val bibleReading: String,
  val language: String,
  val publicationLabel: String,
  val publicationTitle: String,
  val program: List<RemotePart>,
  val openingSong: RemoteSong?,
  val songs: List<RemoteSong>,
  val watchtowerSongs: List<RemoteSong>,
  val mediaLibrary: List<RemoteMediaItem>,
  val openingCommentsSeconds: Int,
  val theme: RemotePublicationTheme = RemotePublicationTheme(),
  val raw: JSONObject,
) {
  val isWeekend: Boolean
    get() = type == "weekend"
  val label: String
    get() = listOf(dateRange, publicationLabel.ifEmpty { publicationTitle })
      .filter { it.isNotEmpty() }
      .joinToString(" · ")
}

data class RemoteSpeaker(
  val name: String,
  val description: String,
  val showDescription: Boolean,
  val raw: JSONObject,
)

data class RemoteVideo(
  val url: String,
  val poster: String,
  val sourceId: String,
  val sessionId: String,
  val title: String,
  val description: String,
  val mediaType: String,
  val playing: Boolean,
  val desiredPlaying: Boolean,
  val showTitle: Boolean,
  val currentTimeSeconds: Double,
  val durationSeconds: Double,
  val volume: Int,
  val partId: String,
  val sectionKey: String,
  val audioOwner: String,
  val overlayClients: Int,
  val status: String = "",
  /** Relógio do servidor quando currentTime foi amostrado (0 = antigo). */
  val telemetryAtMs: Long = 0L,
  /** Sobe a cada seek do servidor; mesma revisão = mesma amostra. */
  val seekRevision: Long = 0L,
  val raw: JSONObject,
) {
  val hasMedia: Boolean
    get() = url.isNotEmpty()
}

data class RemoteResource(
  val label: String = "",
  val title: String = "",
  val subtitle: String = "",
  val url: String = "",
  val caption: String = "",
) {
  val hasUrl: Boolean get() = url.trim().isNotEmpty()
}

data class RemoteOverlay(
  val visible: Boolean,
  /** "cover" | "part" | "video" | "timer" | "speaker" | "resource" | "yeartext" | ... */
  val mode: String,
  val coverDisplay: String,
  val selectedPartId: String,
  val activePartId: String,
  val studyMaterialIndex: Int = 0,
  val speakers: List<RemoteSpeaker>,
  val activeSpeakerIndices: List<Int>,
  val resource: RemoteResource = RemoteResource(),
  val resourceTitle: String,
  val video: RemoteVideo,
  val raw: JSONObject,
)

/** Segmento de `operation.timeline.schedule` (timeline.rs `build_schedule`). */
data class RemoteTimelineSegment(
  val id: String,
  /** "part" | "song" | "opening" | "closing" | "timer" | "placeholder" | ... */
  val kind: String,
  val title: String,
  val sectionKey: String,
  val partId: String,
  val sourceId: String,
  val number: Int,
  val occurrence: Int,
  val order: Double,
  val durationSeconds: Int,
  val durationKnown: Boolean,
  val optional: Boolean,
  val manualOnly: Boolean,
  val isOpening: Boolean,
  val disabled: Boolean,
  val raw: JSONObject,
  /** false = fora do ritmo/relatório (temporizador, placeholders). */
  val countsInPacing: Boolean = true,
)

data class RemoteTimeline(
  /** "idle" | ... (vazio na projeção view, que não traz timeline). */
  val phase: String,
  val activeItemId: String,
  val expectedItemId: String,
  /** Pré-seleção ociosa do servidor (temporizador/cântico inicial). */
  val selectedItemId: String = "",
  val pendingPartId: String,
  val elapsedSeconds: Int,
  val completedSeconds: Int,
  val segmentElapsedSeconds: Int,
  val completedItemIds: List<String>,
  val schedule: List<RemoteTimelineSegment>,
  val raw: JSONObject,
  // Ritmo/pending (bloco 7, mesmos campos do pacingInfo do /remote):
  val sessionId: String = "",
  val actualCompletedSeconds: Int = 0,
  val unknownSegmentCount: Int = 0,
  val pendingCoverAt: String = "",
  // Inserção (bloco 15): parte exibida sobre segmento pausado;
  // ocultar volta à parte de retorno, não avança.
  val insertionReturnItemId: String = "",
  val insertionInsertedItemId: String = "",
  /** Tempo real por segmento (relatório da reunião, paridade PC). */
  val actualSecondsByItemId: Map<String, Int> = emptyMap(),
)

data class RemoteTimer(
  /** "timer" (regressivo) | "stopwatch" | "clock" ... */
  val displayMode: String,
  /** "idle" | "running" | "paused" ... */
  val status: String,
  val durationSeconds: Int,
  val remainingSeconds: Int,
  val elapsedSeconds: Int,
  val elapsedMillis: Long,
  /** Âncora ISO do servidor p/ extrapolar localmente (NET-02). */
  val startedAt: String,
  val zeroAt: String,
  val autoCover: Boolean,
  val preMeetingExplicit: Boolean,
  val raw: JSONObject,
) {
  val isRunning: Boolean
    get() = status == "running"
}

data class QrCustomItem(
  val id: String,
  val label: String = "",
  val title: String = "",
  val subtitle: String = "",
  val url: String = "",
  val caption: String = "",
)

/** Só o que o remote usa; o resto fica em [RemoteState.raw]. View: defaults. */
data class RemoteSettings(
  val sourceLanguage: String,
  val panelTheme: String,
  val lowerThirdLayout: String,
  val lowerThirdTwoLayout: String,
  val speakerSlotCount: Int,
  val speakerPositions: List<String>,
  val nextCueBehavior: String,
  val coverDisplayMode: String,
  val coverYearTextEnabled: Boolean,
  val coverYearTextDelaySeconds: Int,
  val timelineEnabled: Boolean,
  val timelineTimerStepEnabled: Boolean,
  val timelineOpeningSeconds: Int,
  val openingCommentsSeconds: Int,
  val closingCommentsSeconds: Int,
  val videoQuality: String,
  val officialFirst: Boolean,
  /** Datas atípicas manuais (marcas do seletor de semana; só leitura aqui). */
  val memorialDate: String = "",
  val conventionDate: String = "",
  val assemblyDate: String = "",
  val circuitVisitWeek: String = "",
  val raw: JSONObject,
  // Bloco 7: layout LT, ritmo e horário da reunião (programado).
  val lowerThirdLongName: String = "shrink",
  val timelineAutomatic: Boolean = true,
  val timelineAutoPrepare: Boolean = true,
  val timelineAutoStartOnHide: Boolean = true,
  val timelinePacingToleranceSeconds: Int = 30,
  val timelinePacingWarningSeconds: Int = 120,
  val timelineUnknownPolicy: String = "exclude",
  val meetingTimeSource: String = "",
  val meetingTimeManual: String = "",
  // Paridade 1:1 com painel/QR/reunião
  val meetingMode: String = "auto",
  val coverSourceMidweek: String = "publication",
  val coverSourceWeekend: String = "publication",
  val autoCoverDelaySeconds: Int = 5,
  val qrPanelEnabled: Boolean = true,
  val qrInPartEnabled: Boolean = true,
  val qrSelectionMode: String = "all",
  val qrDisplayMode: String = "detailed",
  val qrCustomItems: List<QrCustomItem> = emptyList(),
  val qrPartIds: List<String> = emptyList(),
  val partQrIds: List<String> = emptyList(),
  val partImageHiddenIds: List<String> = emptyList(),
  val partStudyDetailsIds: List<String> = emptyList(),
)

data class RemoteState(
  val version: Int,
  val revision: Long,
  /** Idioma da interface (settings.sourceLanguage ou `language` da projeção view). */
  val language: String,
  val activeProfileId: String,
  val profiles: List<RemoteProfile>,
  val meeting: RemoteMeeting?,
  val mediaItems: List<RemoteMediaItem>,
  val overlay: RemoteOverlay,
  val timer: RemoteTimer,
  val timeline: RemoteTimeline,
  val rehearsal: Boolean,
  val settings: RemoteSettings,
  val visitWeek: String,
  val raw: JSONObject,
  /** Relógio do servidor ao publicar o snapshot (0 = servidor antigo). */
  val serverNowMs: Long = 0L,
) {
  val activeProfile: RemoteProfile?
    get() = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.firstOrNull()

  /**
   * Mídias exibíveis na mesma mescla do remote.html `mediaItems()`:
   * oficiais da biblioteca + custom do escopo, cópia vence oficial pelo
   * sourceId, sem cânticos, teto de 60.
   */
  fun mergedMediaItems(): List<RemoteMediaItem> {
    val meeting = meeting
    val scope =
      if (meeting != null && meeting.year > 0 && meeting.week > 0) {
        meeting.year.toString().padStart(4, '0') + "-" + meeting.week.toString().padStart(2, '0')
      } else {
        ""
      }
    val type = meeting?.type?.ifEmpty { "midweek" } ?: "midweek"
    val byOrder =
      compareBy<RemoteMediaItem> { it.sortOrder }.thenBy { it.sourceOrder }
    val custom =
      mediaItems
        .filter {
          (it.scope.isEmpty() || scope.isEmpty() || it.scope == scope) &&
            (it.meetingType.isEmpty() || it.meetingType == type) &&
            (it.profileId.isEmpty() || activeProfileId.isEmpty() || it.profileId == activeProfileId)
        }
        .map { it.copy(official = false) }
        .sortedWith(byOrder)
    val overridden = custom.map { it.sourceId }.filter { it.isNotEmpty() }.toSet()
    val known = mutableSetOf<String>()
    val official = mutableListOf<RemoteMediaItem>()
    for (item in meeting?.mediaLibrary.orEmpty()) {
      if (item.id.isEmpty() && item.url.isEmpty()) continue
      if (item.sourceId.isNotEmpty() && item.sourceId in overridden) continue
      val key =
        (if (item.isImage) "image" else "video") + "|" +
          item.raw.str("canonicalUrl").ifEmpty { item.url }
            .ifEmpty { item.sourceId }.ifEmpty { item.id }
      if (key in known || (item.id.isNotEmpty() && "id:${item.id}" in known)) continue
      known += key
      if (item.id.isNotEmpty()) known += "id:${item.id}"
      official += item.copy(official = true)
    }
    official.sortWith(byOrder)
    val ordered = if (settings.officialFirst) official + custom else custom + official
    return ordered.filter { it.playUrl.isNotEmpty() && !it.isSong }.take(60)
  }

  companion object {
    fun parse(text: String): RemoteState =
      parse(runCatching { JSONObject(text) }.getOrElse { JSONObject() })

    fun parse(root: JSONObject): RemoteState {
      val settingsJson = root.obj("settings")
      val operation = root.obj("operation")
      return RemoteState(
        version = root.int("version"),
        revision = root.long("revision"),
        language = root.str("language").ifEmpty { settingsJson.str("sourceLanguage") },
        activeProfileId = root.str("activeProfileId"),
        profiles =
          root.objects("profiles").map { p ->
            RemoteProfile(
              id = p.str("id"),
              name = p.str("name"),
              color = p.str("color"),
              congregationName = p.obj("congregation").str("name"),
              raw = p,
            )
          },
        meeting = root.optJSONObject("meeting")?.let(::parseMeeting),
        mediaItems = root.objects("mediaItems").map { parseMediaItem(it, official = false) },
        overlay = parseOverlay(root.obj("overlay")),
        timer = parseTimer(root.obj("timer")),
        timeline = parseTimeline(operation.obj("timeline")),
        rehearsal = operation.bool("rehearsal"),
        settings = parseSettings(settingsJson),
        visitWeek = root.str("visitWeek")
          .ifEmpty { settingsJson.str("circuitVisitWeek") },
        raw = root,
        serverNowMs = root.long("serverNow"),
      )
    }

    private fun parseMeeting(m: JSONObject): RemoteMeeting {
      val publication = m.obj("publication")
      return RemoteMeeting(
        type = m.str("type"),
        year = m.int("year"),
        week = m.int("week"),
        dateRange = m.str("dateRange"),
        bibleReading = m.str("bibleReading"),
        language = m.str("language"),
        publicationLabel = publication.str("label"),
        publicationTitle = publication.str("title"),
        program =
          m.objects("program").mapIndexed { index, p ->
            val d = p.obj("display")
            val st = p.obj("study")
            RemotePart(
              id = p.str("id"),
              number = p.int("number", index + 1),
              title = p.str("title").ifEmpty { p.str("description") },
              section = p.str("section"),
              sectionKey = p.str("sectionKey").ifEmpty { p.str("section") },
              durationLabel = p.str("duration").ifEmpty { p.str("time") },
              durationSeconds = parseDurationSeconds(p.opt("duration") ?: p.opt("time")),
              detail = p.str("detail"),
              imagePath = p.str("imagePath").ifEmpty { p.str("image") },
              imageSourceUrl = p.str("imageSourceUrl"),
              videoUrl = p.str("videoUrl"),
              videoPoster = p.str("videoPoster"),
              editorialOrder = p.double("editorialOrder", index.toDouble()),
              display = RemotePartDisplay(
                title = d.bool("title", default = true),
                duration = d.bool("duration", default = true),
                detail = d.bool("detail", default = true),
                image = d.bool("image", default = true),
                qr = d.bool("qr", default = false),
                study = d.bool("study", default = true),
              ),
              study = RemotePartStudy(
                book = st.str("book"),
                chapter = st.str("chapter"),
                subject = st.str("subject"),
                title = st.str("title"),
                documentId = st.str("documentId"),
                imagePath = st.str("imagePath"),
                materials = st.objects("materials").map { mat ->
                  RemoteStudyMaterial(
                    book = mat.str("book"),
                    chapter = mat.str("chapter"),
                    subject = mat.str("subject"),
                    title = mat.str("title"),
                    documentId = mat.str("documentId"),
                    imagePath = mat.str("imagePath"),
                  )
                },
              ),
              resourceCustom = p.bool("resourceCustom"),
              resourceLabel = p.str("resourceLabel"),
              resourceTitle = p.str("resourceTitle"),
              resourceSubtitle = p.str("resourceSubtitle"),
              resourceUrl = p.str("resourceUrl"),
              resourceCaption = p.str("resourceCaption"),
              raw = p,
            )
          },
        openingSong = m.optJSONObject("openingSong")?.let(::parseSong),
        songs = m.objects("songs").map(::parseSong),
        watchtowerSongs = m.obj("watchtower").objects("songs").map(::parseSong),
        mediaLibrary = m.objects("mediaLibrary").map { parseMediaItem(it, official = true) },
        theme = publication.obj("theme").let { th ->
          val editorial = publication.str("editorialColor")
          RemotePublicationTheme(
            title = th.str("title").ifEmpty { th.str("primary") },
            line = editorial.ifEmpty { th.str("line") },
            accent = editorial.ifEmpty { th.str("accent") },
            meta = th.str("meta"), soft = th.str("soft"), muted = th.str("muted"),
            ink = th.str("ink"), lineSoft = th.str("lineSoft"), accentSoft = th.str("accentSoft"),
          )
        },
        openingCommentsSeconds = m.int("openingCommentsSeconds"),
        raw = m,
      )
    }

    private fun parseSong(s: JSONObject): RemoteSong =
      RemoteSong(
        id = s.str("id"),
        sourceId = s.str("sourceId").ifEmpty { s.str("id") },
        number = s.int("number"),
        occurrence = s.int("occurrence"),
        title = s.str("title").ifEmpty { s.str("label") },
        url = s.str("url"),
        videoUrl = s.str("videoUrl"),
        poster = s.str("poster").ifEmpty { s.str("videoPoster") },
        durationSeconds = parseDurationSeconds(s.opt("duration")),
        raw = s,
      )

    private fun parseMediaItem(item: JSONObject, official: Boolean): RemoteMediaItem =
      RemoteMediaItem(
        id = item.str("id"),
        sourceId = item.str("sourceId"),
        title = item.str("title"),
        name = item.str("name"),
        partTitle = item.str("partTitle"),
        partId = item.str("partId"),
        sectionKey = item.str("sectionKey"),
        role = item.str("role"),
        type = item.str("type").ifEmpty { "video" },
        url = item.str("url").ifEmpty { item.str("localUrl") },
        videoUrl = item.str("videoUrl"),
        poster = item.str("poster").ifEmpty { item.str("videoPoster") },
        durationSeconds =
          item.int("durationSeconds").takeIf { it > 0 }
            ?: parseDurationSeconds(item.opt("duration")),
        number = item.int("number"),
        occurrence = item.int("occurrence"),
        available = item.bool("available", default = true),
        official = official,
        sortOrder = item.double("sortOrder", Double.MAX_VALUE),
        sourceOrder = item.double("sourceOrder", Double.MAX_VALUE),
        scope = item.str("scope"),
        meetingType = item.str("meetingType"),
        profileId = item.str("profileId"),
        raw = item,
      )

    private fun parseOverlay(o: JSONObject): RemoteOverlay {
      val v = o.obj("video")
      val r = o.obj("resource")
      return RemoteOverlay(
        visible = o.bool("visible"),
        mode = o.str("mode", "cover"),
        coverDisplay = o.str("coverDisplay"),
        selectedPartId = o.str("selectedPartId"),
        activePartId = o.str("activePartId"),
        studyMaterialIndex = o.int("studyMaterialIndex", 0).coerceAtLeast(0),
        speakers =
          o.objects("speakers").map { s ->
            RemoteSpeaker(
              name = s.str("name"),
              description = s.str("description"),
              showDescription = s.bool("showDescription", default = true),
              raw = s,
            )
          },
        activeSpeakerIndices = o.intList("activeSpeakerIndices"),
        resource = RemoteResource(
          label = r.str("label"),
          title = r.str("title"),
          subtitle = r.str("subtitle"),
          url = r.str("url"),
          caption = r.str("caption"),
        ),
        resourceTitle = r.str("title"),
        video = parseVideo(v),
        raw = o,
      )
    }

    /** Só o vídeo (telemetria/tick sem parsear o state inteiro). */
    internal fun parseVideo(v: JSONObject): RemoteVideo =
      RemoteVideo(
        url = v.str("url"),
        poster = v.str("poster"),
        sourceId = v.str("sourceId"),
        sessionId = v.str("sessionId"),
        title = v.str("title"),
        description = v.str("description"),
        mediaType = v.str("mediaType"),
        playing = v.bool("playing"),
        desiredPlaying = v.bool("desiredPlaying"),
        showTitle = v.bool("showTitle"),
        currentTimeSeconds = v.double("currentTime"),
        durationSeconds = v.double("duration"),
        volume = v.int("volume", 100),
        partId = v.str("partId"),
        sectionKey = v.str("sectionKey", "neutral"),
        audioOwner = v.str("audioOwner"),
        overlayClients = v.int("overlayClients"),
        status = v.str("status"),
        telemetryAtMs = v.long("telemetryAt"),
        seekRevision = v.long("seekRevision"),
        raw = v,
      )

    internal fun parseTimer(t: JSONObject): RemoteTimer =
      RemoteTimer(
        displayMode = t.str("displayMode", "timer"),
        status = t.str("status", "idle"),
        durationSeconds = t.int("durationSeconds", 300),
        remainingSeconds = t.int("remainingSeconds"),
        elapsedSeconds = t.int("elapsedSeconds"),
        elapsedMillis = t.long("elapsedMillis"),
        startedAt = t.str("startedAt"),
        zeroAt = t.str("zeroAt"),
        autoCover = t.bool("autoCover", default = true),
        preMeetingExplicit = t.bool("preMeetingExplicit"),
        raw = t,
      )

    private fun parseTimeline(t: JSONObject): RemoteTimeline =
      RemoteTimeline(
        phase = t.str("phase"),
        activeItemId = t.str("activeItemId"),
        expectedItemId = t.str("expectedItemId"),
        selectedItemId = t.str("selectedItemId"),
        pendingPartId = t.str("pendingPartId"),
        elapsedSeconds = t.int("elapsedSeconds"),
        completedSeconds = t.int("completedSeconds"),
        segmentElapsedSeconds = t.int("segmentElapsedSeconds"),
        completedItemIds = t.stringList("completedItemIds"),
        sessionId = t.str("sessionId"),
        actualCompletedSeconds = t.int("actualCompletedSeconds"),
        unknownSegmentCount = t.int("unknownSegmentCount"),
        pendingCoverAt = t.str("pendingCoverAt"),
        insertionReturnItemId = t.optJSONObject("insertion")?.optString("returnItemId") ?: "",
        insertionInsertedItemId = t.optJSONObject("insertion")?.optString("insertedItemId") ?: "",
        actualSecondsByItemId =
          t.optJSONObject("actualSecondsByItemId")?.let { actuals ->
            actuals.keys().asSequence().associateWith { id -> actuals.int(id) }
          } ?: emptyMap(),
        schedule =
          t.objects("schedule").mapIndexed { index, s ->
            RemoteTimelineSegment(
              id = s.str("id"),
              kind = s.str("kind"),
              title = s.str("title"),
              sectionKey = s.str("sectionKey"),
              partId = s.str("partId"),
              sourceId = s.str("sourceId"),
              number = s.int("number"),
              occurrence = s.int("occurrence"),
              order = s.double("order", index.toDouble()),
              durationSeconds = s.int("durationSeconds"),
              durationKnown = s.bool("durationKnown"),
              optional = s.bool("optional"),
              manualOnly = s.bool("manualOnly"),
              isOpening = s.bool("isOpening"),
              disabled = s.bool("disabled"),
              countsInPacing = s.bool("countsInPacing", default = true),
              raw = s,
            )
          },
        raw = t,
      )

    private fun parseSettings(s: JSONObject): RemoteSettings =
      RemoteSettings(
        sourceLanguage = s.str("sourceLanguage", "pt"),
        panelTheme = s.str("panelTheme", "dark"),
        lowerThirdLayout = s.str("lowerThirdLayout", "split"),
        lowerThirdTwoLayout = s.str("lowerThirdTwoLayout", "content"),
        speakerSlotCount = s.int("speakerSlotCount", 2).coerceIn(1, 4),
        speakerPositions = s.stringList("speakerPositions"),
        nextCueBehavior = s.str("nextCueBehavior", "preview"),
        coverDisplayMode = s.str("coverDisplayMode", "cover-yeartext"),
        coverYearTextEnabled = s.bool("coverYearTextEnabled", default = true),
        coverYearTextDelaySeconds = s.int("coverYearTextDelaySeconds", 10),
        timelineEnabled = s.bool("timelineEnabled", default = true),
        timelineTimerStepEnabled = s.bool("timelineTimerStepEnabled", default = true),
        timelineOpeningSeconds = s.int("timelineOpeningSeconds", 300),
        openingCommentsSeconds = s.int("openingCommentsSeconds"),
        closingCommentsSeconds = s.int("closingCommentsSeconds", 180),
        videoQuality = s.str("videoQuality", "720p"),
        officialFirst = s.obj("sourceOptions").bool("officialFirst", default = true),
        memorialDate = s.str("memorialDate"),
        conventionDate = s.str("conventionDate"),
        assemblyDate = s.str("assemblyDate"),
        circuitVisitWeek = s.str("circuitVisitWeek"),
        lowerThirdLongName = s.str("lowerThirdLongName", "shrink"),
        timelineAutomatic = s.bool("timelineAutomatic", default = true),
        timelineAutoPrepare = s.bool("timelineAutoPrepare", default = true),
        timelineAutoStartOnHide = s.bool("timelineAutoStartOnHide", default = true),
        timelinePacingToleranceSeconds = s.int("timelinePacingToleranceSeconds", 30),
        timelinePacingWarningSeconds = s.int("timelinePacingWarningSeconds", 120),
        timelineUnknownPolicy = s.str("timelineUnknownPolicy", "exclude"),
        meetingTimeSource = s.str("meetingTimeSource"),
        meetingTimeManual = s.str("meetingTimeManual"),
        meetingMode = s.str("meetingMode", "auto").ifEmpty { "auto" },
        coverSourceMidweek = s.str("coverSourceMidweek", "publication").ifEmpty { "publication" },
        coverSourceWeekend = s.str("coverSourceWeekend", "publication").ifEmpty { "publication" },
        autoCoverDelaySeconds = s.int("autoCoverDelaySeconds", 5),
        qrPanelEnabled = s.bool("qrPanelEnabled", default = true),
        qrInPartEnabled = s.bool("qrInPartEnabled", default = true),
        qrSelectionMode = s.str("qrSelectionMode", "all").ifEmpty { "all" },
        qrDisplayMode = s.str("qrDisplayMode", "detailed").ifEmpty { "detailed" },
        qrCustomItems = s.objects("qrCustomItems").map { item ->
          QrCustomItem(
            id = item.str("id"),
            label = item.str("label"),
            title = item.str("title"),
            subtitle = item.str("subtitle"),
            url = item.str("url"),
            caption = item.str("caption"),
          )
        }.filter { it.title.isNotEmpty() && it.url.isNotEmpty() },
        qrPartIds = s.stringList("qrPartIds"),
        partQrIds = s.stringList("partQrIds"),
        partImageHiddenIds = s.stringList("partImageHiddenIds"),
        partStudyDetailsIds = s.stringList("partStudyDetailsIds"),
        raw = s,
      )
  }
}

/**
 * Duração tolerante, mesma regra de `duration_seconds` (timeline.rs):
 * número = segundos; "mm:ss"/"h:mm:ss" = relógio; "30 min" = 1800;
 * "1 h" = 3600; sem unidade = o próprio número.
 */
internal fun parseDurationSeconds(value: Any?): Int {
  when (value) {
    null, JSONObject.NULL -> return 0
    is Number -> return value.toDouble().let { if (it.isFinite()) it else 0.0 }
      .coerceAtLeast(0.0).let { Math.round(it).toInt() }
  }
  val text = value.toString().trim().replace(',', '.')
  if (text.isEmpty()) return 0
  val clockParts = text.split(':')
  if ((clockParts.size == 2 && clockParts[0].length <= 4) ||
    (clockParts.size == 3 && clockParts[0].length <= 3)
  ) {
    val nums = clockParts.map { it.trim().toLongOrNull() }
    if (nums.all { it != null }) {
      return nums.fold(0L) { acc, n -> acc * 60 + (n ?: 0L) }.toInt().coerceAtLeast(0)
    }
  }
  val num = StringBuilder()
  var seenDot = false
  for (c in text) {
    if (c.isDigit() || (c == '.' && num.isNotEmpty() && !seenDot)) {
      seenDot = seenDot || c == '.'
      num.append(c)
    } else if (num.isNotEmpty()) {
      break
    }
  }
  var seconds = num.toString().toDoubleOrNull() ?: return 0
  val lower = text.lowercase()
  seconds *= when {
    'h' in lower -> 3600.0
    'm' in lower -> 60.0
    else -> 1.0
  }
  return Math.round(seconds).toInt().coerceAtLeast(0)
}

// ---- leitura tolerante (string/número/bool divergente não quebra) ----

internal fun JSONObject.str(key: String, default: String = ""): String =
  when (val v = opt(key)) {
    null -> default
    is String -> v
    is Number, is Boolean -> v.toString()
    else -> default
  }

internal fun JSONObject.int(key: String, default: Int = 0): Int =
  longOrNull(key)?.let { it.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt() }
    ?: default

internal fun JSONObject.long(key: String, default: Long = 0L): Long =
  longOrNull(key) ?: default

internal fun JSONObject.longOrNull(key: String): Long? =
  when (val v = opt(key)) {
    null -> null
    is Number -> v.toLong()
    is String -> v.trim().toLongOrNull() ?: v.trim().toDoubleOrNull()?.toLong()
    else -> null
  }

internal fun JSONObject.double(key: String, default: Double = 0.0): Double =
  when (val v = opt(key)) {
    null -> default
    is Number -> v.toDouble().takeIf { it.isFinite() } ?: default
    is String -> v.trim().toDoubleOrNull()?.takeIf { it.isFinite() } ?: default
    else -> default
  }

internal fun JSONObject.bool(key: String, default: Boolean = false): Boolean =
  when (val v = opt(key)) {
    null -> default
    is Boolean -> v
    is Number -> v.toInt() != 0
    is String -> when (v.trim().lowercase()) {
      "true", "1" -> true
      "false", "0" -> false
      else -> default
    }
    else -> default
  }

internal fun JSONObject.obj(key: String): JSONObject = optJSONObject(key) ?: JSONObject()

internal fun JSONObject.objects(key: String): List<JSONObject> {
  val array = optJSONArray(key) ?: return emptyList()
  return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
}

internal fun JSONObject.intList(key: String): List<Int> {
  val array: JSONArray = optJSONArray(key) ?: return emptyList()
  return (0 until array.length()).mapNotNull { i ->
    when (val v = array.opt(i)) {
      is Number -> v.toInt()
      is String -> v.trim().toIntOrNull()
      else -> null
    }
  }
}

internal fun JSONObject.stringList(key: String): List<String> {
  val array: JSONArray = optJSONArray(key) ?: return emptyList()
  return (0 until array.length()).mapNotNull { i ->
    when (val v = array.opt(i)) {
      is String -> v
      is Number, is Boolean -> v.toString()
      else -> null
    }
  }
}
