package com.example

import com.example.core.RemoteRole
import com.example.core.RemoteSession
import com.example.core.RemoteState
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RemoteModelsTest {

  @Test
  fun parsesFullOperateState() {
    val state = RemoteState.parse(FULL_STATE)

    assertEquals(9, state.version)
    assertEquals(42L, state.revision)
    assertEquals("pt", state.language)
    assertEquals("Congregação Central", state.activeProfile?.congregationName)

    val meeting = state.meeting!!
    assertEquals("midweek", meeting.type)
    assertFalse(meeting.isWeekend)
    assertEquals("12–18 de janeiro", meeting.dateRange)
    assertEquals(2, meeting.program.size)
    assertEquals("1. Tesouros da Palavra de Deus", meeting.program[0].title)
    assertEquals(600, meeting.program[0].durationSeconds) // "10 min"
    assertEquals("treasures", meeting.program[0].sectionKey)
    assertEquals(22, meeting.openingSong?.number)
    assertEquals(1, meeting.songs.size)
    assertEquals(60, meeting.openingCommentsSeconds)

    assertEquals("part", state.overlay.mode)
    assertEquals("part-1", state.overlay.activePartId)
    assertEquals("part-2", state.overlay.selectedPartId)
    assertEquals(listOf(0, 2), state.overlay.activeSpeakerIndices)
    assertEquals("Andrey", state.overlay.speakers[0].name)
    assertTrue(state.overlay.video.playing)
    assertEquals("sess-1", state.overlay.video.sessionId)
    assertEquals(80, state.overlay.video.volume)

    assertEquals("running", state.timer.status)
    assertTrue(state.timer.isRunning)
    assertEquals(240, state.timer.remainingSeconds)

    assertEquals("running", state.timeline.phase)
    assertEquals("part-1", state.timeline.activeItemId)
    assertEquals(3, state.timeline.schedule.size)
    assertEquals("song", state.timeline.schedule[0].kind)
    assertTrue(state.timeline.schedule[0].isOpening)
    assertEquals(180, state.timeline.schedule[2].durationSeconds)
    assertTrue(state.timeline.schedule[2].manualOnly)
    assertEquals(listOf("official-song:0:22"), state.timeline.completedItemIds)

    assertEquals(2, state.settings.speakerSlotCount)
    assertEquals(listOf("left", "right"), state.settings.speakerPositions)
    assertTrue(state.settings.timelineTimerStepEnabled)
    assertEquals(300, state.settings.timelineOpeningSeconds)
    assertTrue(state.settings.officialFirst)
    assertFalse(state.rehearsal)
  }

  @Test
  fun mergedMediaMirrorsRemoteHtmlMerge() {
    val state = RemoteState.parse(FULL_STATE)
    val merged = state.mergedMediaItems()

    // Cópia editada vence o oficial pelo sourceId; cântico da biblioteca
    // sai; manual de outro escopo sai; oficial primeiro.
    assertEquals(listOf("img-1", "copy-1", "manual-1"), merged.map { it.id })
    assertTrue(merged[0].official)
    assertFalse(merged[1].official)
    assertEquals("Vídeo editado", merged[1].title)
    assertTrue(merged[0].isImage)
  }

  @Test
  fun parsesViewProjectionWithoutSettingsOrTimeline() {
    val state =
      RemoteState.parse(
        """
        {"version":9,"revision":7,"language":"en","activeProfileId":"p1",
         "profiles":[{"id":"p1","name":"Central","color":"#123456",
           "congregation":{"name":"Central"}}],
         "meeting":{"year":2026,"week":3,"type":"weekend","dateRange":"Jan 17–18",
           "publication":{"label":"Watchtower","title":"Study article"},
           "program":[{"id":"weekend-2026-3-talk","title":"Public Talk",
             "duration":"30 min","section":"Public Talk","detail":""}],
           "openingSong":null,"songs":[],
           "watchtower":{"songs":[{"number":40,"occurrence":2,"title":"Song 40"}]},
           "mediaLibrary":[{"id":"m1","title":"Image","url":"/cache/a.jpg",
             "type":"image","available":true,"official":true}]},
         "operation":{"rehearsal":false},
         "visitWeek":"2026-W04",
         "overlay":{"visible":true,"mode":"cover","selectedPartId":"",
           "activePartId":"","speakers":[],"activeSpeakerIndices":[],
           "resource":{"title":""},"video":{"url":"","title":"","playing":false}},
         "timer":{"displayMode":"timer","durationSeconds":300,
           "remainingSeconds":300,"elapsedSeconds":0,"elapsedMillis":0,
           "status":"idle","startedAt":""}}
        """.trimIndent(),
      )

    assertEquals("en", state.language)
    assertTrue(state.meeting!!.isWeekend)
    assertEquals(1800, state.meeting.program[0].durationSeconds)
    assertEquals(40, state.meeting.watchtowerSongs[0].number)
    assertNull(state.meeting.openingSong)
    assertTrue(state.mediaItems.isEmpty())
    assertEquals("", state.timeline.phase)
    assertTrue(state.timeline.schedule.isEmpty())
    assertEquals("2026-W04", state.visitWeek)
    // Settings ausentes = defaults do remote, sem quebrar.
    assertEquals(2, state.settings.speakerSlotCount)
    assertEquals(listOf("m1"), state.mergedMediaItems().map { it.id })
  }

  @Test
  fun tolerantToGarbageAndDivergentTypes() {
    val empty = RemoteState.parse("{}")
    assertNull(empty.meeting)
    assertEquals("cover", empty.overlay.mode)
    assertEquals(300, empty.timer.durationSeconds)
    assertTrue(empty.mergedMediaItems().isEmpty())

    val garbage = RemoteState.parse("não é json")
    assertEquals(0L, garbage.revision)

    val divergent =
      RemoteState.parse(
        JSONObject(
          """{"revision":"5","meeting":{"program":"x","mediaLibrary":[42,null]},
              "overlay":{"visible":"true","speakers":"x",
                "activeSpeakerIndices":["1","x",2],
                "video":{"volume":"55","playing":1}},
              "timer":{"status":"paused","durationSeconds":"1:30"},
              "settings":{"speakerSlotCount":99}}""",
        ),
      )
    assertEquals(5L, divergent.revision)
    assertTrue(divergent.meeting!!.program.isEmpty())
    assertTrue(divergent.overlay.visible)
    assertEquals(listOf(1, 2), divergent.overlay.activeSpeakerIndices)
    assertEquals(55, divergent.overlay.video.volume)
    assertTrue(divergent.overlay.video.playing)
    assertEquals(4, divergent.settings.speakerSlotCount) // clamp 1..4
  }

  @Test
  fun durationParsingMatchesTimelineRs() {
    fun partSeconds(duration: String): Int =
      RemoteState.parse(
          """{"meeting":{"program":[{"id":"p","title":"t","duration":$duration}]}}""",
        )
        .meeting!!.program[0].durationSeconds

    assertEquals(1800, partSeconds("\"30 min\""))
    assertEquals(3600, partSeconds("\"1 h\""))
    assertEquals(90, partSeconds("\"1:30\""))
    assertEquals(3723, partSeconds("\"1:02:03\""))
    assertEquals(45, partSeconds("45")) // número = segundos
    assertEquals(0, partSeconds("\"\""))
    assertEquals(0, partSeconds("\"sem tempo\""))
  }

  @Test
  fun sessionParseRolesAndExpiry() {
    val operate =
      RemoteSession.parse(
        JSONObject(
          """{"ok":true,"local":false,"role":"operate","name":"Celular",
             "deviceId":"abc","sessionExpiresAt":1893456000}""",
        ),
      )
    assertEquals(RemoteRole.OPERATE, operate.role)
    assertTrue(operate.canOperate)
    assertEquals(1893456000L, operate.expiresAtEpochSec)

    val view =
      RemoteSession.parse(JSONObject("""{"ok":true,"role":"view","sessionExpiresAt":1893456000000}"""))
    assertEquals(RemoteRole.VIEW, view.role)
    assertFalse(view.canOperate)
    assertEquals(1893456000L, view.expiresAtEpochSec) // ms tolerado -> s

    val local =
      RemoteSession.parse(JSONObject("""{"ok":true,"local":true,"role":"operate"}"""))
    assertTrue(local.canOperate)
    assertNull(local.expiresAtEpochSec)

    assertEquals(RemoteRole.UNKNOWN, RemoteRole.parse("admin"))
    assertEquals(RemoteRole.UNKNOWN, RemoteRole.parse(null))
  }

  private companion object {
    val FULL_STATE =
      """
      {"version":9,"revision":42,"activeProfileId":"p1",
       "profiles":[{"id":"p1","name":"Central","color":"#4b6b55",
         "congregation":{"name":"Congregação Central","guid":"x"}}],
       "meeting":{"type":"midweek","year":2026,"week":3,
         "dateRange":"12–18 de janeiro","bibleReading":"ISAÍAS 40",
         "publication":{"label":"Apostila","title":"Vida e Ministério"},
         "program":[
           {"id":"part-1","number":1,"section":"Tesouros","sectionKey":"treasures",
            "title":"1. Tesouros da Palavra de Deus","duration":"10 min",
            "detail":"","imagePath":"/cache/p1.jpg","editorialOrder":100},
           {"id":"part-2","number":2,"section":"Ministério","sectionKey":"ministry",
            "title":"2. Primeira conversa","duration":"3 min","detail":"(3 min)"}],
         "openingSong":{"number":22,"occurrence":0,"title":"Cântico 22",
           "videoUrl":"/cache/song22.mp4","duration":180},
         "songs":[{"number":22,"occurrence":1,"title":"Cântico 22","duration":180}],
         "watchtower":null,"openingCommentsSeconds":60,
         "mediaLibrary":[
           {"id":"img-1","sourceId":"src-img","title":"Imagem","type":"image",
            "url":"/cache/img.jpg","poster":"/cache/img.jpg","available":true,
            "partId":"part-1","sourceOrder":2},
           {"id":"vid-1","sourceId":"src-vid","title":"Vídeo oficial","type":"video",
            "url":"/cache/vid.mp4","duration":120,"available":true,"sourceOrder":1},
           {"id":"song-lib","sourceId":"src-song","title":"Cântico","type":"video",
            "role":"song","url":"/cache/song.mp4","available":true}]},
       "mediaItems":[
         {"id":"copy-1","sourceId":"src-vid","title":"Vídeo editado","type":"video",
          "url":"/cache/vid-edit.mp4","scope":"2026-03","meetingType":"midweek",
          "profileId":"p1","sourceOrder":1},
         {"id":"manual-1","title":"Manual","type":"video","url":"/cache/manual.mp4",
          "scope":"2026-03","meetingType":"midweek","profileId":"p1","sourceOrder":3},
         {"id":"other-week","title":"Outra semana","type":"video",
          "url":"/cache/other.mp4","scope":"2026-02","meetingType":"midweek",
          "profileId":"p1"}],
       "operation":{"rehearsal":false,"timeline":{
         "phase":"running","activeItemId":"part-1","expectedItemId":"part-2",
         "elapsedSeconds":400,"completedSeconds":180,"segmentElapsedSeconds":220,
         "completedItemIds":["official-song:0:22"],
         "schedule":[
           {"id":"official-song:0:22","kind":"song","title":"Cântico 22",
            "sectionKey":"song","partId":"songs","number":22,"occurrence":0,
            "order":-100000,"durationSeconds":180,"durationKnown":true,
            "isOpening":true},
           {"id":"part-1","kind":"part","title":"1. Tesouros","partId":"part-1",
            "order":100,"durationSeconds":600,"durationKnown":true},
           {"id":"closing-comments","kind":"closing","title":"Comentários finais",
            "order":200.25,"durationSeconds":180,"durationKnown":true,
            "optional":true,"manualOnly":true}]}},
       "overlay":{"visible":true,"mode":"part","coverDisplay":"",
         "selectedPartId":"part-2","activePartId":"part-1",
         "speakers":[{"name":"Andrey","description":"Ancião","showDescription":true},
                     {"name":"","description":"","showDescription":true},
                     {"name":"Maria","description":"","showDescription":false}],
         "activeSpeakerIndices":[0,2],"resource":{"title":"Material"},
         "video":{"url":"/cache/vid.mp4","poster":"","sourceId":"vid-1",
           "sessionId":"sess-1","title":"Vídeo oficial","playing":true,
           "desiredPlaying":true,"showTitle":true,"currentTime":12.5,
           "duration":120,"volume":80,"partId":"part-1","sectionKey":"treasures",
           "audioOwner":"overlay","overlayClients":1}},
       "timer":{"displayMode":"timer","durationSeconds":300,"remainingSeconds":240,
         "elapsedSeconds":60,"elapsedMillis":60000,"status":"running",
         "startedAt":"2026-01-14T19:00:00-03:00","autoCover":true},
       "settings":{"sourceLanguage":"pt","panelTheme":"dark",
         "lowerThirdLayout":"split","speakerSlotCount":2,
         "speakerPositions":["left","right"],"nextCueBehavior":"preview",
         "coverDisplayMode":"cover-yeartext","coverYearTextEnabled":true,
         "timelineEnabled":true,"timelineTimerStepEnabled":true,
         "timelineOpeningSeconds":300,"closingCommentsSeconds":180,
         "videoQuality":"720p","sourceOptions":{"officialFirst":true},
         "circuitVisitWeek":""}}
      """.trimIndent()
  }
}
