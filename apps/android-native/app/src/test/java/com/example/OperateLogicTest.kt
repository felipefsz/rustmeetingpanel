package com.example

import com.example.core.RemoteState
import com.example.core.applyOpeningSongChoice
import com.example.core.displaySongs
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
  fun songCatalogHasNoFixedCapAndChosenOpeningAppears() {
    // Catálogo oficial cresce além de 160 (164 hoje): nada de teto fixo.
    val songsJson =
      (1..200).joinToString(",") { "{\"number\":$it,\"title\":\"Cântico $it\"}" }
    val catalog = parseSongCatalog(JSONObject("{\"songs\":[$songsJson]}"))
    assertEquals(200, catalog.size)
    assertEquals(200, filterCatalog(catalog, "").size)
    assertEquals(listOf(164), filterCatalog(catalog, "164").map { it.number })
    assertEquals(200, catalog.last().number)

    // Fim de semana: escolhido (164) só vive em openingSong, sem id —
    // tem de aparecer primeiro na lista de cânticos, com ids da biblioteca.
    val weekend = state(
      """{"meeting":{"type":"weekend","year":2026,"week":51,"program":[],
        "openingSong":{"number":164,"title":"Cântico 164. Confio em Ti","videoUrl":"https://x/164.mp4","occurrence":0},
        "watchtower":{"songs":[{"number":10,"occurrence":1,"title":"Cântico 10"},
                               {"number":164,"occurrence":2,"title":"Cântico 164. Confio em Ti"}]}},
        "overlay":{},"timer":{},"operation":{},"settings":{}}""")
    val shown = displaySongs(weekend)
    assertEquals(listOf(164, 10, 164), shown.map { it.number })
    assertEquals(listOf(0, 1, 2), shown.map { it.occurrence })
    assertEquals("official-song:0:164", shown[0].id)
    assertEquals("song:0:164", shown[0].sourceId)

    // Meio de semana: openingSong repete songs[0] (occurrence 1), sem duplicar.
    val midweek = state(
      """{"meeting":{"type":"midweek","program":[],
        "openingSong":{"number":22,"occurrence":0,"title":"Cântico 22"},
        "songs":[{"number":22,"occurrence":1,"title":"Cântico 22"},
                 {"number":30,"occurrence":2,"title":"Cântico 30"}]},
        "overlay":{},"timer":{},"operation":{},"settings":{}}""")
    assertEquals(listOf(22, 30), displaySongs(midweek).map { it.number })

    // Escolha local (preview): aparece na hora; 0 volta à programação.
    val chosen = applyOpeningSongChoice(weekend, 161)
    assertEquals(161, chosen.meeting!!.openingSong!!.number)
    assertEquals(161, displaySongs(chosen).first().number)
    assertNull(applyOpeningSongChoice(chosen, 0).meeting!!.openingSong)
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

  @Test
  fun mediaTypeFilterSeparatesVideosAndImages() {
    val s = state(
      """{"meeting":{"type":"midweek","program":[],
        "mediaLibrary":[
          {"id":"img-1","title":"Foto 1","type":"image","url":"/cache/1.jpg"},
          {"id":"vid-1","title":"Vídeo 1","type":"video","url":"/cache/1.mp4"}
        ]},
        "mediaItems":[{"id":"img-2","title":"Foto 2","type":"image","url":"/cache/2.jpg"}],
        "overlay":{},"timer":{},"operation":{},"settings":{}}""")
    val all = s.mergedMediaItems()
    assertEquals(3, com.example.core.filterMediaByType(all, com.example.core.MediaTypeFilter.ALL).size)
    assertEquals(listOf("vid-1"), com.example.core.filterMediaByType(all, com.example.core.MediaTypeFilter.VIDEO).map { it.id })
    assertEquals(listOf("img-1", "img-2"), com.example.core.filterMediaByType(all, com.example.core.MediaTypeFilter.IMAGE).map { it.id })
  }

  @Test
  fun partDisplayTogglesAndProgramCrudBodies() {
    val s = state(
      """{"meeting":{"type":"midweek","program":[
        {"id":"p1","title":"1. Tesouros","imagePath":"/cache/p1.jpg",
         "display":{"title":true,"duration":true,"detail":true,"image":true,"qr":true,"study":true},
         "study":{"book":"Apostila","title":"Tema","documentId":"123456"}},
        {"id":"p2","title":"2. Ministério"}
      ]},
      "overlay":{},"timer":{},"operation":{},
      "settings":{"partQrIds":["p1"],"partImageHiddenIds":["p2"],"partStudyDetailsIds":["p1"]}}""")
    val p1 = s.meeting!!.program[0]
    val p2 = s.meeting!!.program[1]
    assertTrue(com.example.core.partIsImageActive(s, p1))
    assertFalse(com.example.core.partIsImageActive(s, p2))
    assertTrue(com.example.core.partIsQrActive(s, p1))
    assertTrue(com.example.core.partIsStudyActive(s, p1))
    assertFalse(com.example.core.partIsStudyActive(s, p2))
    // Bloco 34: sem display, QR nasce desligado (só manual nas opções);
    // id manual liga mesmo com display.qr=false salvo.
    assertFalse(p2.display.qr)
    val manual = state(
      """{"meeting":{"type":"weekend","program":[
        {"id":"w-study","title":"2. Estudo de A Sentinela",
         "display":{"image":true,"study":true,"qr":false},
         "study":{"book":"A Sentinela","title":"Tema","documentId":"2026602"}}
      ]},
      "overlay":{},"timer":{},"operation":{},
      "settings":{"partQrIds":[],"partStudyDetailsIds":["w-study"]}}""")
    val wStudy = manual.meeting!!.program[0]
    assertFalse(com.example.core.partIsQrActive(manual, wStudy))
    assertTrue(com.example.core.partIsStudyActive(manual, wStudy))
    val manualOn = manual.copy(
      settings = manual.settings.copy(partQrIds = listOf("w-study")))
    assertTrue(com.example.core.partIsQrActive(manualOn, wStudy))

    val toggle = com.example.core.partDisplayToggleBody(p1, image = false, study = true, qr = true)
    assertEquals("update", toggle.getString("action"))
    assertEquals("p1", toggle.getString("id"))
    assertFalse(toggle.getJSONObject("display").getBoolean("image"))
    assertTrue(toggle.getJSONObject("display").getBoolean("qr"))
    assertTrue(toggle.getJSONObject("display").getBoolean("study"))

    val add = com.example.core.partProgramAddBody(
      section = "Nossa Vida Cristã",
      title = "Necessidades locais",
      duration = "15 min",
      detail = "Anúncio",
      imageUrl = "https://example.org/img.png",
      display = com.example.core.RemotePartDisplay(qr = true),
      qrTitle = "Site",
      qrUrl = "https://www.jw.org",
    )
    assertEquals("add", add.getString("action"))
    assertEquals("Necessidades locais", add.getString("title"))
    assertTrue(add.getJSONObject("qr").getBoolean("custom"))
    assertEquals("delete", com.example.core.partProgramDeleteBody("p1").getString("action"))
  }

  @Test
  fun qrResourcesResolveRecognizedAndCustomAndRespectSimpleMode() {
    val s = state(
      """{"language":"pt","meeting":{"type":"midweek","program":[
        {"id":"p1","title":"1. Estudo","study":{"book":"Livro","chapter":"Cap. 1","documentId":"123456"}},
        {"id":"p2","title":"2. Custom","resourceCustom":true,"resourceTitle":"Link","resourceUrl":"https://jw.org/a"}
      ]},
      "overlay":{},"timer":{},"operation":{},
      "settings":{"qrSelectionMode":"all","qrCustomItems":[
        {"id":"c1","label":"Aviso","title":"Formulário","subtitle":"Congregação","url":"https://example.org/f","caption":"Acesse"}
      ]}}""")
    val all = com.example.core.availableQrResources(s)
    assertEquals(3, all.size)
    assertTrue(all[0].url.contains("docid=123456"))
    assertTrue(all[0].url.contains("wtlocale=T"))
    assertEquals("https://jw.org/a", all[1].url)
    assertTrue(all[2].isCustom)

    val simplePayload = com.example.core.overlayResourceBody(all[2], simpleDisplay = true, selectedPartId = "")
    val res = simplePayload.getJSONObject("overlay").getJSONObject("resource")
    assertEquals("Formulário", res.getString("title"))
    assertEquals("", res.getString("subtitle"))
    assertEquals("https://example.org/f", res.getString("url"))

    val selectedOnly = s.copy(settings = s.settings.copy(qrSelectionMode = "selected", qrPartIds = listOf("p2")))
    val filtered = com.example.core.availableQrResources(selectedOnly)
    assertEquals(listOf("p2", "c1"), filtered.map { it.id })

    // Bloco 28: QR num POST só, resource no corpo da ação.
    val qrBody = com.example.core.qrActionBody(all[2], simpleDisplay = false, selectedPartId = "")
    assertEquals("qr", qrBody.getString("action"))
    assertEquals("https://example.org/f", qrBody.getJSONObject("resource").getString("url"))
    assertEquals("Formulário", qrBody.getJSONObject("resource").getString("title"))

    assertEquals("weekend", com.example.core.meetingTypeBody("weekend").getString("mode"))
    assertEquals("auto", com.example.core.meetingTypeBody("unknown").getString("mode"))
  }
}
