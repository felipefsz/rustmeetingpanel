package com.example

import com.example.core.InsetPublish
import com.example.core.insetPublishDecision
import com.example.ui.remote.posterDecodeBucket
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Regressão de lag das animações (blocos 17–20): inset medido das
 * barras publicando a cada frame de `animateContentSize` e pôster
 * decodificado a 1920 px p/ thumb (LRU de 8 MB guardava um só).
 */
class PerfRegressionTest {

  @Test
  fun insetAnimationFramesSettleInsteadOfPublishingPerFrame() {
    // No ar expandindo: altura anda ~10 px/frame a partir do
    // publicado. Nenhum frame publica; só o assentado (debounce).
    var published = 300
    var last = 300
    for (frame in 1..18) {
      val measured = 300 + frame * 10
      assertEquals(
        InsetPublish.SETTLE,
        insetPublishDecision(published, last, measured, jumpThresholdPx = 84),
      )
      last = measured
    }
    // Assentou igual ao publicado de novo: nada a fazer.
    published = last
    assertEquals(
      InsetPublish.IGNORE,
      insetPublishDecision(published, last, last, jumpThresholdPx = 84),
    )
  }

  @Test
  fun insetDiscreteJumpsPublishImmediately() {
    // 1ª medição e salto discreto (rotação/rail) não esperam debounce.
    assertEquals(
      InsetPublish.NOW,
      insetPublishDecision(0, 0, 420, jumpThresholdPx = 84),
    )
    assertEquals(
      InsetPublish.NOW,
      insetPublishDecision(420, 420, 180, jumpThresholdPx = 84),
    )
  }

  @Test
  fun posterBucketCoversDisplayWithoutFullSizeThumb() {
    assertEquals(0, posterDecodeBucket(0))
    // Thumb de grade ~510 px físicos: bucket 640, nunca 1920.
    assertEquals(640, posterDecodeBucket(510))
    assertEquals(384, posterDecodeBucket(264))
    // Preview largo e tela cheia: qualidade integral onde aparece.
    assertEquals(1280, posterDecodeBucket(1080))
    assertEquals(1920, posterDecodeBucket(2400))
    // Bucket sempre >= exibido (sem perda visível).
    for (px in listOf(1, 100, 384, 385, 639, 960, 1279, 1500)) {
      assertEquals(true, posterDecodeBucket(px) >= px)
    }
  }
}
