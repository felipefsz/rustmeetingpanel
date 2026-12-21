package com.example

import com.example.core.RemoteState
import com.example.core.calendarMarks
import com.example.core.filterCatalog
import com.example.core.findSavedMedia
import com.example.core.isoWeekOf
import com.example.core.mediaCanDelete
import com.example.core.mediaDeleteBody
import com.example.core.mediaGroupOf
import com.example.core.mediaSaveBody
import com.example.core.meetingIsWeekend
import com.example.core.mondayOf
import com.example.core.openingSongBody
import com.example.core.parseSongCatalog
import com.example.core.refreshCurrentBody
import com.example.core.refreshWeekBody
import com.example.core.specialMarksInWeek
import com.example.core.watchtowerOpeningSong
import com.example.core.weekIdentity
import com.example.core.weekLoadIsLive
import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Bloco 6: semana/atípica, cântico inicial, mídia CRUD (espelho remote.html). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OperateLogicTest {

  private fun state(json: String): RemoteState = RemoteState.parse(json)

  @Test
  fun isoWeekMatchesRemote() {
    // 20/12/2026 (domingo) pertence à semana 51, segunda 14/12.
    val id = isoWeekOf(LocalDate.of(2026, 12, 20))
    assertEquals(2026, id.year)
    assertEquals(51, id.week)
    assertEquals(LocalDate.of(2026, 12, 14), id.monday)
    assertEquals(LocalDate.of(2026, 12, 20), id.sunday)
    // Virada ISO: 01/01/2027 (sexta) ainda é semana 53 de 2026.
    val turn = isoWeekOf(LocalDate.of(2027, 1, 1))
    assertEquals(2026, turn.year)
    assertEquals(53, turn.week)
    assertEquals(LocalDate.of(2026, 12, 28), mondayOf(2026, 53))
    assertNull(mondayOf(2026, 54))
    assertNull(weekIdentity(1999, 10))
    assertNull(weekIdentity(2026, 0))
  }

  @Test
  fun calendarMarksSpecialVsVisit() {
    val s = state(
      """{"settings":{"memorialDate":"2027-04-01","assemblyDate":"2027-02-06",
        "conventionDate":"2027-07-02","circuitVisitWeek":"2027-W10"},
        "meeting":{"type":"midweek","year":2027,"week":5,"program":[]},
        "overlay":{},"timer":{},"operation":{}}""")
    val today = LocalDate.of(2027, 1, 1)
    val marks = calendarMarks(null, s.settings, s.visitWeek, today)
    assertEquals(setOf("memorial", "assembly", "convention", "visit"),
      marks.map { it.kind }.toSet())
    // Assembleia 06/02/2027 cai na semana 5: trava (sem reunião local).
    val w5 = weekIdentity(2027, 5)!!
    assertEquals(listOf("assembly"), specialMarksInWeek(marks, w5).map { it.kind })
    // Visita do viajante marca mas não trava.
    val w10 = weekIdentity(2027, 10)!!
    assertTrue(specialMarksInWeek(marks, w10).isEmpty())
    assertTrue(marks.any { it.kind == "visit" && it.date == w10.monday })
    // Marca manual passada não revive.
    val past = calendarMarks(null, s.settings, "", LocalDate.of(2027, 5, 1))
    assertFalse(past.any { it.kind == "memorial" || it.kind == "assembly" })
  }

  @Test
  fun calendarMarksFromHubPayload() {
    val s = state("""{"settings":{},"meeting":{"program":[]},"overlay":{},"timer":{},"operation":{}}""")
    val cal = JSONObject(
      """{"calendar":{"memorialDate":"2027-04-01","events":[
        {"kind":"convention","date":"2027-07-02","endDate":"2027-07-04","label":""},
        {"kind":"assembly","date":"2027-02-06","label":"CE-021 A"}]}}""")
    val marks = calendarMarks(cal, s.settings, "", LocalDate.of(2027, 1, 1))
    assertEquals(3, marks.size)
    assertTrue(marks.first { it.kind == "assembly" }.label.contains("CE-021 A"))
    assertEquals(LocalDate.of(2027, 7, 4),
      marks.first { it.kind == "convention" }.endDate)
  }

  @Test
  fun weekLoadLiveAndBodies() {
    val s = state(
      """{"meeting":{"type":"midweek","year":2026,"week":51,"program":[]},
        "operation":{"timeline":{"phase":"running","schedule":[]}},
        "overlay":{"visible":true,"mode":"part","video":{}},"timer":{},"settings":{}}""")
    assertFalse(weekLoadIsLive(s, weekIdentity(2026, 51)!!))
    assertTrue(weekLoadIsLive(s, weekIdentity(2026, 52)!!))
    val body = refreshWeekBody(weekIdentity(2026, 52)!!, confirmLive = true)
    assertEquals(2026, body.getInt("year"))
    assertEquals(52, body.getInt("week"))
    assertTrue(body.getBoolean("force"))
    assertTrue(body.getBoolean("confirmLive"))
    assertFalse(refreshWeekBody(weekIdentity(2026, 52)!!, false).has("confirmLive"))
    // Atualizar agora = semana carregada.
    assertEquals(51, refreshCurrentBody(s).getInt("week"))
  }

  @Test
  fun weekendOpeningSongInformedWins() {
    val s = state(
      """{"meeting":{"type":"weekend","year":2026,"week":51,"program":[],
        "openingSong":{"number":22,"title":"Cântico 22. Que venha o reino de Deus!"},
        "watchtower":{"songs":[{"number":10,"title":"Cântico 10. Louvemos a Jeová"},
                               {"number":30,"title":"Cântico 30"}]}},
        "overlay":{},"timer":{},"operation":{},"settings":{}}""")
    assertTrue(meetingIsWeekend(s))
    assertEquals(22, s.meeting!!.openingSong!!.number)
    assertEquals(10, watchtowerOpeningSong(s)!!.number)
    assertEquals(0, openingSongBody(0).getInt("number"))
    assertEquals(22, openingSongBody(22).getInt("number"))
    val catalog = parseSongCatalog(JSONObject(
      """{"songs":[{"number":22,"title":"Que venha o reino"},{"number":0,"title":"x"}]}"""))
    assertEquals(1, catalog.size)
    assertEquals(1, filterCatalog(catalog, "22").size)
    assertEquals(1, filterCatalog(catalog, "reino").size)
    assertEquals(0, filterCatalog(catalog, "zzz").size)
    // Meio de semana não é fim de semana mesmo com Sentinela presente.
    val mid = state(
      """{"meeting":{"type":"midweek","program":[{"id":"p","sectionKey":"treasures","title":"1"}],
        "watchtower":{"songs":[{"number":10,"title":"Cântico 10"}]}},
        "overlay":{},"timer":{},"operation":{},"settings":{}}""")
    assertFalse(meetingIsWeekend(mid))
  }

  @Test
  fun mediaSaveEditOfficialCreatesCopyPreservingContext() {
    val s = state(
      """{"activeProfileId":"p1",
        "meeting":{"type":"midweek","year":2026,"week":51,"program":[],
          "mediaLibrary":[{"id":"img-1","sourceId":"src-img","title":"Imagem","type":"image",
            "url":"/cache/img.jpg","source":"official","partId":"part-1",
            "partTitle":"1. Tesouros","groupTitle":"Tesouros","sourceOrder":3,
            "description":"desc","paragraph":4}]},
        "mediaItems":[{"id":"manual-1","title":"Manual","type":"video",
          "url":"https://example.org/v.mp4","source":"manual"}],
        "overlay":{},"timer":{},"operation":{},"settings":{}}""")
    val items = s.mergedMediaItems()
    val official = items.first { it.official }
    val manual = items.first { !it.official }
    val body = mediaSaveBody(official, " Novo título ", "image", " https://example.org/i.jpg ", "")
    assertEquals("save", body.getString("action"))
    assertEquals("", body.getString("id")) // cópia nova
    assertEquals("src-img", body.getString("sourceId"))
    assertEquals("Novo título", body.getString("title"))
    // Contexto preservado (omitir zeraria no servidor).
    assertEquals("part-1", body.getString("partId"))
    assertEquals("Tesouros", body.getString("groupTitle"))
    assertEquals("desc", body.getString("description"))
    assertEquals(4, body.getInt("paragraph"))
    // Editar manual mantém id; adicionar nasce manual sem sourceId.
    assertEquals("manual-1",
      mediaSaveBody(manual, "M", "video", "https://example.org/v.mp4", "").getString("id"))
    val add = mediaSaveBody(null, "Nova", "video", "https://example.org/n.mp4", "")
    assertEquals("", add.getString("id"))
    assertEquals("manual", add.getString("source"))
    // Excluir: oficial nunca; cópia/manual sim.
    assertFalse(mediaCanDelete(official))
    assertTrue(mediaCanDelete(manual))
    assertEquals("manual-1", mediaDeleteBody(manual).getString("id"))
    assertEquals("Tesouros", mediaGroupOf(official))
    // Seleção pós-save segue sourceId da cópia.
    assertEquals(official.key, findSavedMedia(items, official, "https://x")!!.key)
  }
}
