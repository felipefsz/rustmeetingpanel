package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.core.RemoteState
import com.example.ui.RemoteNativeScreen
import com.example.ui.theme.MeetingPanelTheme
import java.io.File
import java.io.FileOutputStream
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Prints das telas nativas sem emulador (Robolectric NATIVE + captureToImage). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RemoteScreenshotTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun captureNativeTabs() {
    val outDir =
      File(
        System.getenv("MP_SHOTS_DIR")
          ?: (System.getProperty("user.home") + "/workspace/meetingpanel-work/shots-android-native")
      )
    outDir.mkdirs()
    composeTestRule.setContent {
      MeetingPanelTheme {
        RemoteNativeScreen(
          targetUrl = "http://192.168.0.10:9387/remote",
          host = "192.168.0.10:9387",
          isPairing = false,
          onChangePc = {},
          onScanNewQr = {},
          previewState = RemoteState.parse(STATE),
        )
      }
    }
    composeTestRule.waitForIdle()
    fun shot(name: String) {
      val view = composeTestRule.activity.window.decorView
      val bitmap =
        Bitmap.createBitmap(
          view.width.coerceAtLeast(1),
          view.height.coerceAtLeast(1),
          Bitmap.Config.ARGB_8888,
        )
      view.draw(Canvas(bitmap))
      FileOutputStream(File(outDir, name)).use {
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
      }
    }
    shot("01-inicio.png")
    for ((label, file) in
      listOf(
        "Timeline" to "02-timeline.png",
        "Mídias" to "03-midias.png",
        "Partes" to "04-partes.png",
        "Mais" to "05-mais.png",
      )) {
      composeTestRule.onNodeWithText(label).performClick()
      composeTestRule.waitForIdle()
      shot(file)
    }
  }

  companion object {
    val STATE =
      """
      {"version":9,"revision":42,"activeProfileId":"p1",
       "profiles":[{"id":"p1","name":"Central","color":"#4b6b55",
         "congregation":{"name":"Congregação Central","guid":"x"}},
        {"id":"p2","name":"Banguê","color":"#2a6b77",
         "congregation":{"name":"Congregação Banguê","guid":"y"}}],
       "meeting":{"type":"midweek","year":2026,"week":51,
         "dateRange":"14–20 de dezembro","bibleReading":"EZEQUIEL 5-6",
         "publication":{"label":"Apostila","title":"Nossa Vida e Ministério Cristão","theme":{"title":"#4f2b0f","line":"#8a5a2b","accent":"#7a3b2e","meta":"#686868","soft":"#f7efe8","muted":"#d5c2af","ink":"#4f2b0f","lineSoft":"#e3d3bd","accentSoft":"#ecd9d2"}},
         "program":[
           {"id":"part-1","number":1,"section":"Tesouros da Palavra de Deus","sectionKey":"treasures",
            "title":"1. Tesouros da Palavra de Deus","duration":"10 min","detail":"","editorialOrder":100},
           {"id":"part-2","number":2,"section":"Faça Seu Melhor no Ministério","sectionKey":"ministry",
            "title":"2. Primeira conversa","duration":"3 min","detail":"(3 min)"},
           {"id":"part-3","number":7,"section":"Nossa Vida Cristã","sectionKey":"living",
            "title":"7. Por que não participamos de cerimônias nacionalistas?","duration":"15 min","detail":"Consideração."}],
         "openingSong":{"number":49,"occurrence":0,"title":"Cântico 49. Como alegrar a Jeová","duration":112},
         "songs":[{"number":49,"occurrence":1,"title":"Cântico 49. Como alegrar a Jeová","duration":112},
                  {"number":153,"occurrence":0,"title":"Cântico 153. Quero ser um jovem leal","duration":261}],
         "watchtower":null,"openingCommentsSeconds":60,
         "mediaLibrary":[
           {"id":"img-1","sourceId":"src-img","title":"Israelitas adorando uma imagem no templo em Jerusalém.","type":"image",
            "url":"/cache/img.jpg","poster":"/cache/img.jpg","available":true,"partId":"part-1","sourceOrder":1},
           {"id":"vid-1","sourceId":"src-vid","title":"Seja neutro em todas as ocasiões","type":"video",
            "url":"/cache/vid.mp4","duration":120,"available":true,"sourceOrder":2}]},
       "mediaItems":[],
       "operation":{"rehearsal":false,"timeline":{
         "phase":"running","activeItemId":"part-1","expectedItemId":"part-2",
         "elapsedSeconds":400,"completedSeconds":180,"segmentElapsedSeconds":220,
         "completedItemIds":["official-song:0:49"],
         "schedule":[
           {"id":"pre-meeting-timer","kind":"timer","title":"Temporizador","order":-200000,
            "durationSeconds":300,"durationKnown":true,"optional":true},
           {"id":"official-song:0:49","kind":"song","title":"Cântico 49","sectionKey":"song",
            "partId":"songs","number":49,"occurrence":0,"order":-100000,
            "durationSeconds":112,"durationKnown":true,"isOpening":true},
           {"id":"opening-comments","kind":"opening","title":"Comentários iniciais","order":-50000,
            "durationSeconds":60,"durationKnown":true},
           {"id":"part-1","kind":"part","title":"1. Tesouros da Palavra de Deus","partId":"part-1",
            "order":100,"durationSeconds":600,"durationKnown":true},
           {"id":"part-2","kind":"part","title":"2. Primeira conversa","partId":"part-2",
            "order":200,"durationSeconds":180,"durationKnown":true},
           {"id":"closing-comments","kind":"closing","title":"Comentários finais","order":900,
            "durationSeconds":180,"durationKnown":true,"optional":true,"manualOnly":true}]}},
       "overlay":{"visible":true,"mode":"part","coverDisplay":"",
         "selectedPartId":"part-2","activePartId":"part-1",
         "speakers":[{"name":"Andrey Felipe","description":"Banguê","showDescription":true},
                     {"name":"Maria","description":"","showDescription":false}],
         "activeSpeakerIndices":[0],"resource":{"title":"Material"},
         "video":{"url":"/cache/outro.mp4","poster":"","sourceId":"src-outro","sessionId":"s1","title":"Vídeo no ar",
           "playing":true,"desiredPlaying":false,"showTitle":true,"currentTime":0,
           "duration":0,"volume":80,"audioOwner":"overlay"}},
       "timer":{"displayMode":"timer","durationSeconds":600,"remainingSeconds":380,
         "elapsedSeconds":220,"elapsedMillis":220000,"status":"paused","startedAt":""},
       "settings":{"speakerSlotCount":2,"speakerPositions":["left","right"],
         "timelineTimerStepEnabled":true,"timelineOpeningSeconds":300,"officialFirst":true}}
      """.trimIndent()
  }
}
