package com.example

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.core.RemoteState
import com.example.ui.remote.LiveClock
import com.example.ui.remote.MiniOverlayPreviewKind
import com.example.ui.remote.PersistentNoAirBar
import com.example.ui.remote.overlaySectionColor
import com.example.ui.remote.resolveActiveSpeakers
import com.example.ui.remote.resolveCoverArtCandidates
import com.example.ui.remote.FrozenPreviewLiveAction
import com.example.ui.remote.coverLoopShowsYearText
import com.example.ui.remote.previewLiveConfirmEnabled
import com.example.ui.remote.resolveCoverVariant
import com.example.ui.remote.resolveMiniOverlayPreview
import com.example.ui.remote.resolveOverlayPalette
import com.example.ui.remote.resolvePartViewData
import com.example.ui.remote.resolveSectionIconKey
import com.example.ui.remote.splitYearText
import com.example.ui.theme.MeetingPanelTheme
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w411dp-h891dp")
class MiniOverlayPreviewTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun baseJson(): JSONObject =
    JSONObject().apply {
      put(
        "meeting",
        JSONObject().apply {
          put("type", "midweek")
          put("dateRange", "21-27 de dezembro")
          put("bibleReading", "ISAÍAS 11-12")
          put(
            "publication",
            JSONObject().apply {
              put("label", "Apostila Dec 2026")
              put("title", "Nossa Vida e Ministério Cristão")
              put("period", "NOVEMBRO–DEZEMBRO DE 2026")
              put("coverPath", "/cache/pub/cover.jpg")
              put(
                "theme",
                JSONObject().apply {
                  put("title", "#4F2B0F")
                  put("line", "#808080")
                  put("accent", "#2A6B77")
                  put("meta", "#686868")
                },
              )
            },
          )
          put(
            "program",
            JSONArray().apply {
              put(
                JSONObject().apply {
                  put("id", "part-1")
                  put("title", "Tesouros da Palavra")
                  put("section", "TESOUROS")
                  put("sectionKey", "treasures")
                  put("duration", "10 min")
                  put("detail", "Isaías 11:1-10")
                  put("imagePath", "/cache/part1.jpg")
                  put(
                    "study",
                    JSONObject().apply {
                      put("book", "Estudo Bíblico")
                      put("chapter", "Lição 12")
                      put("subject", "Isaías")
                      put("title", "A promessa de paz")
                    },
                  )
                }
              )
            },
          )
        },
      )
      put(
        "overlay",
        JSONObject().apply {
          put("visible", true)
          put("mode", "cover")
          put("coverDisplay", "cover")
          put("activePartId", "part-1")
          put(
            "speakers",
            JSONArray().apply {
              put(
                JSONObject().apply {
                  put("name", "João Silva")
                  put("description", "Presidente")
                  put("showDescription", true)
                }
              )
              put(
                JSONObject().apply {
                  put("name", "Maria Oliveira")
                  put("description", "Leitura")
                  put("showDescription", false)
                }
              )
            },
          )
          put("activeSpeakerIndices", JSONArray())
          put(
            "resource",
            JSONObject().apply {
              put("label", "QR CODE")
              put("title", "Doações")
              put("subtitle", "donate.jw.org")
              put("url", "https://donate.jw.org")
              put("caption", "Leia no site")
            },
          )
          put("video", JSONObject())
        },
      )
      put(
        "settings",
        JSONObject().apply {
          put("qrInPartEnabled", true)
          put("partQrIds", JSONArray())
          put("partImageHiddenIds", JSONArray())
          put("partStudyDetailsIds", JSONArray())
        },
      )
    }

  @Test
  fun hiddenWithoutSpeakersResolvesHidden() {
    val json = baseJson()
    json.getJSONObject("overlay").put("visible", false)
    val model = resolveMiniOverlayPreview(RemoteState.parse(json))
    assertEquals(MiniOverlayPreviewKind.HIDDEN, model.kind)
  }

  @Test
  fun hiddenWithActiveSpeakersResolvesMultiSpeakerSlots() {
    val json = baseJson()
    json.getJSONObject("overlay").apply {
      put("visible", false)
      put("activeSpeakerIndices", JSONArray().put(0).put(1))
    }
    val state = RemoteState.parse(json)
    val model = resolveMiniOverlayPreview(state)
    assertEquals(MiniOverlayPreviewKind.SPEAKER, model.kind)
    assertEquals("João Silva · Maria Oliveira", model.headline)
    assertEquals("Presidente", model.subline)

    val slots = resolveActiveSpeakers(state)
    assertEquals(2, slots.size)
    assertEquals("Presidente", slots[0].description)
    assertEquals("", slots[1].description)
  }

  @Test
  fun coverAndYeartextDistinguishModesAndSplitQuote() {
    val coverJson = baseJson()
    val state = RemoteState.parse(coverJson)
    val cover = resolveMiniOverlayPreview(state)
    assertEquals(MiniOverlayPreviewKind.COVER, cover.kind)
    assertEquals("Apostila Dec 2026", cover.headline)
    assertEquals(listOf("/cache/pub/cover.jpg"), resolveCoverArtCandidates(state.meeting))

    coverJson.getJSONObject("overlay").put("coverDisplay", "yeartext")
    val yt = resolveMiniOverlayPreview(RemoteState.parse(coverJson), yearText = "‘Venha!’ Quem ouve diga — Apo. 22:17")
    assertEquals(MiniOverlayPreviewKind.YEARTEXT, yt.kind)
    assertEquals("‘Venha!’ Quem ouve diga — Apo. 22:17", yt.headline)

    val split = splitYearText(yt.headline)
    assertEquals("‘Venha!’ Quem ouve diga", split.quote)
    assertEquals("Apo. 22:17", split.reference)
  }

  @Test
  fun paletteRuleFallsBackToGoldOnDesaturatedLineAndMatchesSections() {
    val unsaturatedState = RemoteState.parse(baseJson())
    val unsatPalette = resolveOverlayPalette(unsaturatedState)
    assertEquals(Color(0xFFAB7800), unsatPalette.ruleColor)

    val saturatedJson = baseJson().apply {
      getJSONObject("meeting").getJSONObject("publication").getJSONObject("theme").put("line", "#2A6B77")
    }
    val satPalette = resolveOverlayPalette(RemoteState.parse(saturatedJson))
    assertEquals(Color(0xFF2A6B77), satPalette.ruleColor)

    assertEquals(Color(0xFF2A6B77), overlaySectionColor("treasures"))
    assertEquals(Color(0xFF2A6B77), overlaySectionColor("neutral"))
    assertEquals(Color(0xFFAB7800), overlaySectionColor("ministry"))
    assertEquals(Color(0xFF942924), overlaySectionColor("life"))
  }

  @Test
  fun partViewDataHonorsHiddenImagesStudyDetailsInlineQrAndWatchtowerIcon() {
    val json = baseJson()
    json.getJSONObject("settings").apply {
      put("partImageHiddenIds", JSONArray().put("part-1"))
      put("partStudyDetailsIds", JSONArray().put("part-1"))
      put("partQrIds", JSONArray().put("part-1"))
    }
    val state = RemoteState.parse(json)
    val partData = resolvePartViewData(state)
    assertFalse(partData.showPartImage)
    assertTrue(partData.showStudyDetails)
    assertTrue(partData.showPartQr)
    assertEquals("Estudo Bíblico", partData.studyBook)
    assertEquals("Lição 12 Isaías", partData.studyContext)
    assertEquals("A promessa de paz", partData.studyTitle)

    val wtJson = baseJson()
    wtJson.getJSONObject("meeting").apply {
      put("type", "weekend")
      put(
        "program",
        JSONArray().put(
          JSONObject().apply {
            put("id", "wt-study")
            put("title", "Estudo de A Sentinela")
            put("section", "A SENTINELA")
            put("sectionKey", "neutral")
          }
        ),
      )
    }
    val wtState = RemoteState.parse(wtJson)
    assertEquals(
      "watchtower",
      resolveSectionIconKey("neutral", wtState.meeting?.program?.firstOrNull(), wtState.meeting),
    )
  }

  @Test
  fun partTimerQrAndMediaResolveExpectedKinds() {
    val partJson = baseJson()
    partJson.getJSONObject("overlay").put("mode", "part")
    val part = resolveMiniOverlayPreview(RemoteState.parse(partJson))
    assertEquals(MiniOverlayPreviewKind.PART, part.kind)
    assertEquals("Tesouros da Palavra", part.headline)
    assertEquals("10 min", part.badge)

    val timerJson = baseJson()
    timerJson.getJSONObject("overlay").put("mode", "timer")
    val timer = resolveMiniOverlayPreview(RemoteState.parse(timerJson))
    assertEquals(MiniOverlayPreviewKind.TIMER, timer.kind)

    val qrJson = baseJson()
    qrJson.getJSONObject("overlay").put("mode", "qr")
    val qr = resolveMiniOverlayPreview(RemoteState.parse(qrJson))
    assertEquals(MiniOverlayPreviewKind.QR, qr.kind)
    assertEquals("Doações", qr.headline)

    val videoJson = baseJson()
    videoJson.getJSONObject("overlay").apply {
      put("mode", "video")
      put(
        "video",
        JSONObject().apply {
          put("url", "/media/test.mp4")
          put("sessionId", "sess-1")
          put("title", "Vídeo da Semana")
          put("mediaType", "video")
          put("status", "playing")
        },
      )
    }
    val video = resolveMiniOverlayPreview(RemoteState.parse(videoJson))
    assertEquals(MiniOverlayPreviewKind.VIDEO, video.kind)
    assertEquals("Vídeo da Semana", video.headline)
  }

  @Test
  fun floatingNoAirBarExpandsToMaximizedOverlayPreviewAndCloses() {
    val json = baseJson()
    json.getJSONObject("overlay").put("mode", "part")
    val state = RemoteState.parse(json)
    rule.setContent {
      MeetingPanelTheme {
        // Dentro da largura do qualificador (411dp): 420dp era
        // coagido e alimentava a animação inicial da barra.
        Box(Modifier.width(400.dp)) {
        PersistentNoAirBar(
          state = state,
          canOperate = true,
          clock = LiveClock(),
          canUndo = false,
          reduceTransparency = false,
          onTogglePause = {},
          onHideLive = {},
          onUndo = {},
          post = { _, _, _ -> },
        )
        }
      }
    }
    // Avança o relógio: animateContentSize da barra clipa a thumb
    // até a animação terminar (waitForIdle sozinho não avança).
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
    // Um só alvo de expansão: com thumb visível, sem botão expandir.
    rule.onNodeWithTag("overlay_preview_thumb").assertIsDisplayed().performClick()
    rule.onNodeWithTag("overlay_preview_expand_button").assertDoesNotExist()
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()

    rule.onNodeWithTag("mini_overlay_fullscreen").assertIsDisplayed()
    rule.onNodeWithTag("mini_overlay_status_chip").assertIsDisplayed()
    rule.onNodeWithTag("mini_overlay_approx_label").assertIsDisplayed()
    rule.onNodeWithTag("mini_overlay_quick_bar").assertIsDisplayed()
    // Palco é um nó semântico só (clearAndSet): detalhe da cena
    // não é nó de texto separado p/ TalkBack.
    rule.onNodeWithTag("mini_overlay_approx_chip").assertIsDisplayed()
    rule.onNodeWithTag("mini_overlay_fullscreen_close").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("mini_overlay_fullscreen").assertDoesNotExist()
  }

  @Test
  fun maximizedOverlayPreviewHidesQuickControlsForViewerRole() {
    val json = baseJson()
    json.getJSONObject("overlay").put("mode", "part")
    val state = RemoteState.parse(json)
    rule.setContent {
      MeetingPanelTheme {
        // Estreito: sem thumb, só o botão expandir (split).
        Box(Modifier.width(320.dp)) {
        PersistentNoAirBar(
          state = state,
          canOperate = false,
          clock = LiveClock(),
          canUndo = false,
          reduceTransparency = false,
          onTogglePause = {},
          onHideLive = {},
          onUndo = {},
        )
        }
      }
    }
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
    rule.onNodeWithTag("overlay_preview_thumb").assertDoesNotExist()
    rule.onNodeWithTag("overlay_preview_expand_button").performClick()
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
    rule.onNodeWithTag("mini_overlay_fullscreen").assertIsDisplayed()
    rule.onNodeWithTag("mini_overlay_quick_bar").assertDoesNotExist()
  }

  @Test
  fun lowerThirdTravelsOverPartAndVideoScenes() {
    val partJson = baseJson()
    partJson.getJSONObject("overlay").apply {
      put("mode", "part")
      put("activeSpeakerIndices", JSONArray().put(0))
    }
    val part = resolveMiniOverlayPreview(RemoteState.parse(partJson))
    assertEquals(MiniOverlayPreviewKind.PART, part.kind)
    assertEquals(listOf("João Silva"), part.speakers.map { it.name })
    assertTrue(part.isLive)

    val videoJson = baseJson()
    videoJson.getJSONObject("overlay").apply {
      put("mode", "video")
      put("activeSpeakerIndices", JSONArray().put(0).put(1))
      put(
        "video",
        JSONObject().apply {
          put("url", "/media/test.mp4")
          put("sessionId", "sess-1")
          put("title", "Vídeo")
          put("mediaType", "video")
          put("status", "playing")
        },
      )
    }
    val video = resolveMiniOverlayPreview(RemoteState.parse(videoJson))
    assertEquals(MiniOverlayPreviewKind.VIDEO, video.kind)
    assertEquals(2, video.speakers.size)
  }

  @Test
  fun coverVariantFollowsOverlayRulesAndLoopPhase() {
    // Loop padrão: capa primeiro, texto do ano depois do delay.
    val loopJson = baseJson()
    loopJson.getJSONObject("overlay").put("coverDisplay", "cover-yeartext")
    val loopState = RemoteState.parse(loopJson)
    assertEquals("cover-yeartext", resolveCoverVariant(loopState))
    val loop = resolveMiniOverlayPreview(loopState, yearText = "Texto — Sal. 1:1")
    assertEquals(MiniOverlayPreviewKind.COVER, loop.kind)
    assertEquals("cover-yeartext", loop.coverVariant)
    assertFalse(coverLoopShowsYearText(0, 10))
    assertFalse(coverLoopShowsYearText(9, 10))
    assertTrue(coverLoopShowsYearText(10, 10))
    assertTrue(coverLoopShowsYearText(19, 10))
    assertFalse(coverLoopShowsYearText(20, 10))

    // Desligado nas configurações: variante yeartext vira capa,
    // igual ao overlay real.
    val offJson = baseJson()
    offJson.getJSONObject("overlay").put("coverDisplay", "yeartext")
    offJson.getJSONObject("settings").put("coverYearTextEnabled", false)
    val off = resolveMiniOverlayPreview(RemoteState.parse(offJson), yearText = "Texto — Sal. 1:1")
    assertEquals("cover", off.coverVariant)
    assertEquals(MiniOverlayPreviewKind.COVER, off.kind)

    // Sem texto do ano: capa, nunca leitura bíblica como citação.
    val emptyJson = baseJson()
    emptyJson.getJSONObject("overlay").put("coverDisplay", "yeartext")
    val empty = resolveMiniOverlayPreview(RemoteState.parse(emptyJson), yearText = "")
    assertEquals(MiniOverlayPreviewKind.COVER, empty.kind)
    assertEquals("yeartext", empty.coverVariant)
  }

  @Test
  fun frozenLiveConfirmOnlyForFrozenNextCueTarget() {
    val frozen =
      FrozenPreviewLiveAction(
        title = "Próxima deixa",
        detail = "Exibir próxima: X",
        body = JSONObject().put("action", "nextCue"),
        notice = null,
        nextCuePartId = "part-2",
        isNextCue = true,
      )
    assertTrue(previewLiveConfirmEnabled(frozen, "part-2"))
    assertFalse(previewLiveConfirmEnabled(frozen, "part-3"))
    assertFalse(previewLiveConfirmEnabled(frozen, null))
    val cover =
      FrozenPreviewLiveAction(
        title = "Capa",
        detail = "Põe a capa no ar agora.",
        body = JSONObject(),
        notice = null,
      )
    assertTrue(previewLiveConfirmEnabled(cover, null))
  }
}
