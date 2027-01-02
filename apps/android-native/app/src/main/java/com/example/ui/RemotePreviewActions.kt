package com.example.ui

import com.example.core.QrCustomItem
import com.example.core.RemotePart
import com.example.core.RemotePartDisplay
import com.example.core.RemotePartStudy
import com.example.core.RemoteResource
import com.example.core.RemoteSpeaker
import com.example.core.RemoteState
import com.example.core.applyOpeningSongChoice
import com.example.core.optimisticTimer
import org.json.JSONObject

internal fun applyLocalPreviewAction(
  cur: RemoteState,
  path: String,
  body: JSONObject,
): RemoteState {
  val action = body.optString("action")
  return when (path) {
    "/api/timer" ->
      when (action) {
        // Otimista completo (bloco 25): elapsedMillis/startedAt junto,
        // senão zerar/ajustar só aparecia quando o SSE voltava.
        "start", "pause", "reset", "setDuration", "adjust", "displayMode" ->
          cur.copy(
            timer = optimisticTimer(
              cur.timer, action,
              value = body.optInt("value", cur.timer.durationSeconds),
              mode = body.optString("value", cur.timer.displayMode),
            )
          )
        "autoCover" ->
          cur.copy(timer = cur.timer.copy(autoCover = body.optBoolean("value", cur.timer.autoCover)))
        else -> cur
      }
    "/api/action" ->
      when (action) {
        "hide" -> cur.copy(overlay = cur.overlay.copy(visible = false))
        "cover" ->
          cur.copy(
            overlay = cur.overlay.copy(
              visible = true,
              mode = "cover",
              coverDisplay = body.optString("coverDisplay", cur.overlay.coverDisplay),
            )
          )
        "timer" -> cur.copy(overlay = cur.overlay.copy(visible = true, mode = "timer"))
        // Reiniciar otimista (bloco 23): sem isto a UI esperava o SSE
        // (segundos em polling). SSE reconcilia o resto.
        "timelineReset" -> cur.copy(timeline = cur.timeline.copy(
          phase = "idle", activeItemId = "", expectedItemId = "",
          selectedItemId = cur.timeline.schedule
            .firstOrNull { it.raw.optBoolean("defaultSelected") }?.id ?: "",
          pendingPartId = "", sessionId = "", pendingCoverAt = "",
          insertionReturnItemId = "", insertionInsertedItemId = "",
          elapsedSeconds = 0, completedSeconds = 0, segmentElapsedSeconds = 0,
          completedItemIds = emptyList(), actualCompletedSeconds = 0))
        "qr" -> {
          // Otimista com o resource do corpo (bloco 28): a barra No ar
          // e o gerenciador já mostram o QR certo antes do SSE.
          val res = body.optJSONObject("resource")
          cur.copy(
            overlay = cur.overlay.copy(
              visible = true,
              mode = "qr",
              resource = if (res == null) cur.overlay.resource else com.example.core.RemoteResource(
                label = res.optString("label"),
                title = res.optString("title"),
                subtitle = res.optString("subtitle"),
                url = res.optString("url"),
                caption = res.optString("caption"),
              ),
            )
          )
        }
        "select" ->
          cur.copy(overlay = cur.overlay.copy(selectedPartId = body.optString("partId", cur.overlay.selectedPartId)))
        "part" -> {
          val partId = body.optString("partId", cur.overlay.selectedPartId)
          cur.copy(overlay = cur.overlay.copy(visible = true, mode = "part", activePartId = partId, selectedPartId = partId))
        }
        "nextCue" -> {
          val target = com.example.core.nextCueTarget(cur)
          if (target == null) cur
          else if (cur.settings.nextCueBehavior == "air")
            cur.copy(
              overlay = cur.overlay.copy(
                visible = true, mode = "part",
                activePartId = target.id, selectedPartId = target.id,
                activeSpeakerIndices = emptyList(),
              )
            )
          else cur.copy(overlay = cur.overlay.copy(selectedPartId = target.id))
        }
        else -> cur
      }
    "/api/speaker" ->
      when (action) {
        "toggle" -> {
          val idx = body.optInt("index", -1)
          val next =
            if (idx in cur.overlay.activeSpeakerIndices) cur.overlay.activeSpeakerIndices - idx
            else if (idx >= 0) cur.overlay.activeSpeakerIndices + idx
            else cur.overlay.activeSpeakerIndices
          cur.copy(
            overlay = cur.overlay.copy(
              visible = if (next.isNotEmpty()) true else cur.overlay.visible,
              mode = if (next.isNotEmpty()) "speaker" else cur.overlay.mode,
              activeSpeakerIndices = next,
            )
          )
        }
        "set" -> {
          val arr = body.optJSONArray("indices")
          val next = buildList {
            if (arr != null) for (i in 0 until arr.length()) add(arr.optInt(i))
          }
          cur.copy(
            overlay = cur.overlay.copy(
              visible = if (next.isNotEmpty()) true else cur.overlay.visible,
              mode = if (next.isNotEmpty()) "speaker" else cur.overlay.mode,
              activeSpeakerIndices = next,
            )
          )
        }
        "update" -> {
          val idx = body.optInt("index", -1)
          val list = cur.overlay.speakers.toMutableList()
          while (list.size <= idx && idx >= 0) list.add(RemoteSpeaker("", "", false, JSONObject()))
          if (idx in list.indices) {
            list[idx] = list[idx].copy(
              name = body.optString("name", list[idx].name),
              description = body.optString("description", list[idx].description),
              showDescription = body.optBoolean("showDescription", list[idx].showDescription),
            )
          }
          cur.copy(overlay = cur.overlay.copy(speakers = list))
        }
        "layout" ->
          cur.copy(
            settings = cur.settings.copy(
              speakerSlotCount = body.optInt("speakerSlotCount", cur.settings.speakerSlotCount),
              lowerThirdLayout = body.optString("lowerThirdLayout", cur.settings.lowerThirdLayout),
              lowerThirdLongName = body.optString("lowerThirdLongName", cur.settings.lowerThirdLongName),
              lowerThirdTwoLayout = body.optString("lowerThirdTwoLayout", cur.settings.lowerThirdTwoLayout),
            )
          )
        else -> cur
      }
    "/api/state" -> {
      val ov = body.optJSONObject("overlay") ?: return cur
      val res = ov.optJSONObject("resource")
      val nextResource =
        if (res != null) {
          RemoteResource(
            label = res.optString("label"),
            title = res.optString("title"),
            subtitle = res.optString("subtitle"),
            url = res.optString("url"),
            caption = res.optString("caption"),
          )
        } else cur.overlay.resource
      cur.copy(
        overlay = cur.overlay.copy(
          resource = nextResource,
          resourceTitle = nextResource.title.ifBlank { cur.overlay.resourceTitle },
          studyMaterialIndex = ov.optInt("studyMaterialIndex", cur.overlay.studyMaterialIndex),
        )
      )
    }
    "/api/weekend-opening-song" -> applyOpeningSongChoice(cur, body.optInt("number", 0))
    "/api/meeting-type" ->
      cur.copy(settings = cur.settings.copy(meetingMode = body.optString("mode", cur.settings.meetingMode)))
    "/api/settings" -> {
      val s = body.optJSONObject("settings") ?: body
      val st = cur.settings
      val customItems = s.optJSONArray("qrCustomItems")?.let { arr ->
        buildList {
          for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
              QrCustomItem(
                id = o.optString("id"),
                label = o.optString("label"),
                title = o.optString("title"),
                subtitle = o.optString("subtitle"),
                url = o.optString("url"),
                caption = o.optString("caption"),
              )
            )
          }
        }
      } ?: st.qrCustomItems
      // Bloco 37 (AI Studio bloco 1): as 11 chaves restantes da
      // allowlist remota também otimistas — todas as 24 de
      // REMOTE_SETTINGS_KEYS sem esperar o eco do SSE. Array vazio
      // em qrPartIds limpa; chave ausente preserva o valor atual.
      val qrPartIds = s.optJSONArray("qrPartIds")?.let { arr ->
        buildList {
          for (i in 0 until arr.length()) {
            arr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
          }
        }
      } ?: st.qrPartIds
      cur.copy(
        settings = st.copy(
          meetingMode = s.optString("meetingMode", st.meetingMode),
          coverSourceMidweek = s.optString("coverSourceMidweek", st.coverSourceMidweek),
          coverSourceWeekend = s.optString("coverSourceWeekend", st.coverSourceWeekend),
          coverDisplayMode = s.optString("coverDisplayMode", st.coverDisplayMode),
          coverYearTextEnabled = s.optBoolean("coverYearTextEnabled", st.coverYearTextEnabled),
          coverYearTextDelaySeconds = s.optInt("coverYearTextDelaySeconds", st.coverYearTextDelaySeconds),
          lowerThirdTwoLayout = s.optString("lowerThirdTwoLayout", st.lowerThirdTwoLayout),
          nextCueBehavior = s.optString("nextCueBehavior", st.nextCueBehavior),
          autoCoverDelaySeconds = s.optInt("autoCoverDelaySeconds", st.autoCoverDelaySeconds),
          qrPanelEnabled = s.optBoolean("qrPanelEnabled", st.qrPanelEnabled),
          qrInPartEnabled = s.optBoolean("qrInPartEnabled", st.qrInPartEnabled),
          qrSelectionMode = s.optString("qrSelectionMode", st.qrSelectionMode),
          qrDisplayMode = s.optString("qrDisplayMode", st.qrDisplayMode),
          qrPartIds = qrPartIds,
          timelineEnabled = s.optBoolean("timelineEnabled", st.timelineEnabled),
          timelineAutomatic = s.optBoolean("timelineAutomatic", st.timelineAutomatic),
          timelineAutoPrepare = s.optBoolean("timelineAutoPrepare", st.timelineAutoPrepare),
          timelineAutoStartOnHide = s.optBoolean("timelineAutoStartOnHide", st.timelineAutoStartOnHide),
          timelineTimerStepEnabled = s.optBoolean("timelineTimerStepEnabled", st.timelineTimerStepEnabled),
          timelineOpeningSeconds = s.optInt("timelineOpeningSeconds", st.timelineOpeningSeconds),
          openingCommentsSeconds = s.optInt("openingCommentsSeconds", st.openingCommentsSeconds),
          closingCommentsSeconds = s.optInt("closingCommentsSeconds", st.closingCommentsSeconds),
          timelinePacingToleranceSeconds = s.optInt("timelinePacingToleranceSeconds", st.timelinePacingToleranceSeconds),
          timelinePacingWarningSeconds = s.optInt("timelinePacingWarningSeconds", st.timelinePacingWarningSeconds),
          qrCustomItems = customItems,
        )
      )
    }
    "/api/program" -> {
      val meeting = cur.meeting ?: return cur
      val dispObj = body.optJSONObject("display")
      val studyObj = body.optJSONObject("study")
      val qrObj = body.optJSONObject("qr")
      fun parseDisplay(base: RemotePartDisplay): RemotePartDisplay =
        if (dispObj == null) base
        else RemotePartDisplay(
          title = dispObj.optBoolean("title", base.title),
          duration = dispObj.optBoolean("duration", base.duration),
          detail = dispObj.optBoolean("detail", base.detail),
          image = dispObj.optBoolean("image", base.image),
          qr = dispObj.optBoolean("qr", base.qr),
          study = dispObj.optBoolean("study", base.study),
        )
      when (action) {
        "add" -> {
          val id = "custom-${meeting.program.size + 1}"
          val disp = parseDisplay(RemotePartDisplay())
          val newPart = RemotePart(
            id = id,
            number = meeting.program.size + 1,
            title = body.optString("title"),
            section = body.optString("section", "PROGRAMA"),
            sectionKey = "living",
            durationLabel = body.optString("duration"),
            durationSeconds = 0,
            detail = body.optString("detail"),
            imagePath = body.optString("imageUrl"),
            imageSourceUrl = body.optString("imageUrl"),
            videoUrl = "",
            videoPoster = "",
            editorialOrder = (meeting.program.size + 1) * 100.0,
            display = disp,
            study = RemotePartStudy(
              book = studyObj?.optString("book").orEmpty(),
              subject = studyObj?.optString("context").orEmpty(),
              title = studyObj?.optString("title").orEmpty(),
            ),
            resourceCustom = qrObj?.optBoolean("custom", false) == true,
            resourceTitle = qrObj?.optString("title").orEmpty(),
            resourceSubtitle = qrObj?.optString("subtitle").orEmpty(),
            resourceUrl = qrObj?.optString("url").orEmpty(),
            resourceCaption = qrObj?.optString("caption").orEmpty(),
            raw = body,
          )
          cur.copy(
            meeting = meeting.copy(program = meeting.program + newPart),
            settings = cur.settings.copy(
              partQrIds = if (disp.qr) cur.settings.partQrIds + id else cur.settings.partQrIds,
              partImageHiddenIds = if (!disp.image) cur.settings.partImageHiddenIds + id else cur.settings.partImageHiddenIds,
              partStudyDetailsIds = if (disp.study) cur.settings.partStudyDetailsIds + id else cur.settings.partStudyDetailsIds,
            ),
          )
        }
        "update" -> {
          val id = body.optString("id")
          var nextDisp = RemotePartDisplay()
          val nextProg = meeting.program.map { part ->
            if (part.id != id) part
            else {
              val disp = parseDisplay(part.display)
              nextDisp = disp
              part.copy(
                title = body.optString("title", part.title),
                section = body.optString("section", part.section),
                durationLabel = body.optString("duration", part.durationLabel),
                detail = body.optString("detail", part.detail),
                imagePath = body.optString("imageUrl", part.imagePath),
                imageSourceUrl = body.optString("imageUrl", part.imageSourceUrl),
                display = disp,
                study = if (studyObj != null) part.study.copy(
                  book = studyObj.optString("book", part.study.book),
                  subject = studyObj.optString("context", part.study.subject),
                  title = studyObj.optString("title", part.study.title),
                ) else part.study,
                resourceCustom = qrObj?.optBoolean("custom", part.resourceCustom) ?: part.resourceCustom,
                resourceTitle = qrObj?.optString("title", part.resourceTitle) ?: part.resourceTitle,
                resourceSubtitle = qrObj?.optString("subtitle", part.resourceSubtitle) ?: part.resourceSubtitle,
                resourceUrl = qrObj?.optString("url", part.resourceUrl) ?: part.resourceUrl,
                resourceCaption = qrObj?.optString("caption", part.resourceCaption) ?: part.resourceCaption,
              )
            }
          }
          val qrIds = cur.settings.partQrIds.filterNot { it == id } + if (nextDisp.qr) listOf(id) else emptyList()
          val imgHidden = cur.settings.partImageHiddenIds.filterNot { it == id } + if (!nextDisp.image) listOf(id) else emptyList()
          val studyIds = cur.settings.partStudyDetailsIds.filterNot { it == id } + if (nextDisp.study) listOf(id) else emptyList()
          cur.copy(
            meeting = meeting.copy(program = nextProg),
            settings = cur.settings.copy(
              partQrIds = qrIds,
              partImageHiddenIds = imgHidden,
              partStudyDetailsIds = studyIds,
            ),
          )
        }
        "delete" -> {
          val id = body.optString("id")
          cur.copy(
            meeting = meeting.copy(program = meeting.program.filterNot { it.id == id }),
            overlay = cur.overlay.copy(
              selectedPartId = if (cur.overlay.selectedPartId == id) "" else cur.overlay.selectedPartId,
              activePartId = if (cur.overlay.activePartId == id) "" else cur.overlay.activePartId,
            ),
          )
        }
        else -> cur
      }
    }
    "/api/video" -> {
      val v = cur.overlay.video
      when (action) {
        "play" -> {
          val sid = body.optString("sourceId", body.optString("id"))
          val mType = body.optString("type", "video")
          val isImg = mType.equals("image", ignoreCase = true)
          cur.copy(
            overlay = cur.overlay.copy(
              visible = true,
              mode = "video",
              video = v.copy(
                url = body.optString("url", v.url),
                poster = body.optString("poster", v.poster),
                sourceId = sid,
                sessionId = "preview-video-$sid",
                title = body.optString("title", v.title),
                mediaType = mType,
                playing = !isImg,
                desiredPlaying = !isImg,
                // Título atômico (igual servidor): imagem já nasce
                // com título na 1ª exibição, sem esperar o SSE.
                showTitle = isImg && body.optBoolean("showTitle", false),
                currentTimeSeconds = 0.0,
                durationSeconds = body.optDouble("duration", 0.0),
                sectionKey = body.optString("sectionKey", "media"),
                status = if (isImg) "ready" else "playing",
              ),
            )
          )
        }
        "stop" ->
          cur.copy(
            overlay = cur.overlay.copy(
              visible = if (cur.overlay.mode == "video") false else cur.overlay.visible,
              video = v.copy(
                url = "",
                sourceId = "",
                sessionId = "",
                title = "",
                playing = false,
                desiredPlaying = false,
                showTitle = false,
                currentTimeSeconds = 0.0,
                durationSeconds = 0.0,
                status = "idle",
              ),
            )
          )
        "pause" -> cur.copy(overlay = cur.overlay.copy(video = v.copy(playing = false, desiredPlaying = false)))
        "resume" -> cur.copy(overlay = cur.overlay.copy(video = v.copy(playing = true, desiredPlaying = true)))
        "seek" ->
          cur.copy(
            overlay = cur.overlay.copy(
              video = v.copy(
                currentTimeSeconds = body.optDouble("position", v.currentTimeSeconds)
                  .coerceIn(0.0, v.durationSeconds.coerceAtLeast(0.0))
              )
            )
          )
        "volume" ->
          cur.copy(overlay = cur.overlay.copy(video = v.copy(volume = body.optInt("volume", v.volume).coerceIn(0, 100))))
        "setTitle" ->
          cur.copy(overlay = cur.overlay.copy(video = v.copy(showTitle = body.optBoolean("visible", false))))
        else -> cur
      }
    }
    else -> cur
  }
}
