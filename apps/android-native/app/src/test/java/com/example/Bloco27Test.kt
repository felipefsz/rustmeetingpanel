package com.example

import com.example.core.RemoteState
import android.graphics.Bitmap
import com.example.ui.remote.LiveClock
import com.example.ui.remote.MediaPreviewCache
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Bloco 27 frente A: tick por domínio, sem segundo de parede fora do relógio. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR")
class Bloco27TickTest {

  private fun timer(displayMode: String, status: String) =
    RemoteState.parseTimer(
      JSONObject(
        """{"displayMode":"$displayMode","status":"$status","durationSeconds":600,
           "elapsedSeconds":220,"elapsedMillis":220000,"startedAt":""}"""
      )
    )

  @Test
  fun `virada do relogio monotônico nao escreve tick fora do modo relogio`() {
    val clock = LiveClock()
    // Âncoras ancoradas em 10_500: o segundo visível vira em 11_500,
    // não na fronteira do relógio monotônico (11_000).
    clock.reconcileTick(
      timer = timer("timer", "running"),
      segmentKey = "sess|part-1|running",
      segmentElapsedSeconds = 220,
      segmentRunning = true,
      video = RemoteState.parseVideo(JSONObject()),
      mediaRunning = false,
      serverNowMs = 0L,
      nowMs = 10_500,
    )
    assertFalse(clock.advanceTick(11_000))
    assertFalse(clock.advanceTick(11_499))
    assertTrue(clock.advanceTick(11_500))
    assertFalse(clock.advanceTick(11_900))
  }

  @Test
  fun `modo relogio continua virando no segundo de parede`() {
    val clock = LiveClock()
    clock.reconcileTick(
      timer = timer("clock", "idle"),
      segmentKey = "sess||idle",
      segmentElapsedSeconds = 0,
      segmentRunning = false,
      video = RemoteState.parseVideo(JSONObject()),
      mediaRunning = false,
      serverNowMs = 0L,
      nowMs = 20_500,
    )
    // Parede real manda: monotônico cruza 21_000 sem a parede virar
    // = sem tick; parede vira (monotônico no meio do segundo) = tick.
    assertTrue(clock.advanceTick(20_600, wallNowMs = 1_000_400)) // sincroniza a parede do teste
    assertFalse(clock.advanceTick(21_100, wallNowMs = 1_000_900))
    assertTrue(clock.advanceTick(21_200, wallNowMs = 1_001_000))
  }

  @Test
  fun `force escreve tick mesmo sem segundo virar`() {
    val clock = LiveClock()
    clock.reconcileTick(
      timer = timer("timer", "running"),
      segmentKey = "sess|part-1|running",
      segmentElapsedSeconds = 220,
      segmentRunning = true,
      video = RemoteState.parseVideo(JSONObject()),
      mediaRunning = false,
      serverNowMs = 0L,
      nowMs = 10_500,
    )
    assertFalse(clock.advanceTick(10_600))
    assertTrue(clock.advanceTick(10_600, force = true))
    assertTrue(clock.advanceTick(10_600, force = true))
  }

  @Test
  fun `cache poster bucket0 integral e maior bucket cobre pedido`() {
    MediaPreviewCache.clear()
    try {
      val integral = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
      val bucket640 = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
      val bucket1280 = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
      MediaPreviewCache.put("http://pc/a.jpg", integral)
      MediaPreviewCache.put("http://pc/b.jpg#640", bucket640)
      MediaPreviewCache.put("http://pc/b.jpg#1280", bucket1280)
      // Bucket 0 (não medido): integral já na 1ª composição, sem flash.
      assertSame(integral, MediaPreviewCache.get("http://pc/a.jpg", 0))
      assertEquals(1920, MediaPreviewCache.getWithBucket("http://pc/a.jpg", 0)?.second)
      // Pedido menor que o cacheado: menor bucket que cobre (>= pedido).
      assertSame(bucket640, MediaPreviewCache.get("http://pc/b.jpg", 448))
      assertEquals(640, MediaPreviewCache.getWithBucket("http://pc/b.jpg", 512)?.second)
      assertSame(bucket1280, MediaPreviewCache.get("http://pc/b.jpg", 960))
    } finally {
      MediaPreviewCache.clear()
    }
  }
}
