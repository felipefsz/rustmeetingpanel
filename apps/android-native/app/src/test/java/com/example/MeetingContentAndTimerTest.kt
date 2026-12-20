package com.example

import com.example.network.MeetingContentApi
import com.example.system.LiveTimerParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MeetingContentAndTimerTest {

  @Test
  fun parsePreflightJsonExtractsChecksAndMediaItems() {
    val json =
      """
      {
        "ok": true,
        "checkedAt": "2026-12-14T18:00:00Z",
        "checks": [
          {"id": "meeting", "status": "ok", "label": "Dados da reunião", "detail": "Semana 14-20 pronta"},
          {"id": "speakers", "status": "warning", "label": "Oradores", "detail": "Nenhum"}
        ],
        "items": [
          {"id": "song1", "title": "Cântico 42", "status": "ok", "detail": "Cópia local pronta"}
        ]
      }
      """.trimIndent()

    val report = MeetingContentApi.parsePreflightJson(json)
    assertNotNull(report)
    assertEquals(2, report!!.checks.size)
    assertEquals("ok", report.checks[0].status)
    assertEquals(1, report.items.size)
    assertEquals("Cântico 42", report.items[0].title)
  }

  @Test
  fun parseCalendarJsonHandlesEnvelopeAndMemorialFields() {
    val json =
      """
      {
        "ok": true,
        "calendar": {
          "memorialDate": "2026-04-02",
          "memorialDays": 12,
          "yearText": "Texto do ano exemplo",
          "dailyText": "Texto diário exemplo",
          "source": "official"
        }
      }
      """.trimIndent()

    val cal = MeetingContentApi.parseCalendarJson(json)
    assertNotNull(cal)
    assertEquals("2026-04-02", cal!!.memorialDate)
    assertEquals(12L, cal.memorialDays)
    assertEquals("Texto do ano exemplo", cal.yearText)
    assertEquals("Texto diário exemplo", cal.dailyText)
  }

  @Test
  fun parseStateJsonComputesRunningCountdownAndOvertime() {
    val raw =
      """
      {
        "timer": {
          "status": "running",
          "displayMode": "timer",
          "durationSeconds": 300,
          "remainingSeconds": 300,
          "elapsedSeconds": 0,
          "startedAt": "2026-12-14T19:00:00Z"
        },
        "overlay": {
          "visible": true,
          "mode": "part",
          "activePartId": "p2"
        },
        "meeting": {
          "program": [
            {"id": "p1", "title": "Cântico inicial"},
            {"id": "p2", "title": "Tesouros da Palavra de Deus"}
          ]
        }
      }
      """.trimIndent()

    val snap = LiveTimerParser.parseStateJson(raw)
    assertNotNull(snap)
    assertTrue(snap!!.isRunning)
    assertEquals("Tesouros da Palavra de Deus", snap.activeOverlayLabel)

    val startedMs = snap.startedAtEpochMs!!
    assertEquals(180L, snap.currentSeconds(startedMs + 120_000L))
    assertEquals(-30L, snap.currentSeconds(startedMs + 330_000L))
    assertEquals("03:00", LiveTimerParser.formatSeconds(180L))
    assertEquals("-00:30", LiveTimerParser.formatSeconds(-30L))
  }

  @Test
  fun parseStateJsonSupportsStopwatchAndMalformedPayload() {
    val raw =
      """
      {
        "timer": {
          "status": "paused",
          "displayMode": "stopwatch",
          "elapsedSeconds": 95
        },
        "overlay": {
          "visible": true,
          "mode": "cover"
        }
      }
      """.trimIndent()

    val snap = LiveTimerParser.parseStateJson(raw)
    assertNotNull(snap)
    assertEquals("Capa", snap!!.activeOverlayLabel)
    assertEquals(95L, snap.currentSeconds())
    assertEquals("01:35", LiveTimerParser.formatSeconds(snap.currentSeconds()))
    assertNull(LiveTimerParser.parseStateJson("{invalid"))
  }

  @Test
  fun meetingGateCountsPausedAndActivePart() {
    fun active(json: String) = LiveTimerParser.parseStateJson(json)!!.meetingActive
    // Pausado no meio da parte continua sendo reunião.
    assertTrue(active("""{"timer":{"status":"paused"},"overlay":{"visible":false}}"""))
    assertTrue(active("""{"timer":{"status":"waiting"},"overlay":{"visible":false}}"""))
    // Parte ativa conta mesmo com timer parado e overlay oculto.
    assertTrue(
      active("""{"timer":{"status":"idle"},"overlay":{"visible":false,"activePartId":"p1"}}""")
    )
    assertFalse(
      active("""{"timer":{"status":"idle"},"overlay":{"visible":false,"activePartId":""}}""")
    )
  }
}
