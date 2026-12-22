package com.example

import com.example.core.ServerOffsetEstimator
import com.example.core.parseIsoEpochMs
import com.example.core.timerModeCapabilities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bloco 18: sincronia do timer pelo relógio do servidor + zerar nos dois modos. */
class Bloco18Test {
  @Test
  fun offsetLearnsLeastTransitSample() {
    val est = ServerOffsetEstimator()
    // Servidor 10 s à frente; amostras com trânsito de 800/100/500 ms.
    est.observe(serverNowMs = 1_010_000L, wallReceiptMs = 1_000_800L)
    est.observe(serverNowMs = 1_020_000L, wallReceiptMs = 1_010_100L)
    est.observe(serverNowMs = 1_030_000L, wallReceiptMs = 1_020_500L)
    assertEquals(9_900L, est.offsetMs)
    // Elapsed exato: startedAt no frame do servidor.
    assertEquals(60_000L, est.elapsedMs(1_000_000L, wallNowMs = 1_050_100L))
  }

  @Test
  fun offsetRelearnsAfterClockJump() {
    val est = ServerOffsetEstimator()
    est.observe(1_010_000L, 1_000_000L)
    est.observe(2_000_000L, 1_100_000L)
    assertEquals(900_000L, est.offsetMs)
    est.observe(0L, 1_100_000L)
    assertEquals(900_000L, est.offsetMs)
  }

  @Test
  fun parseIsoWithFraction() {
    assertNotNull(parseIsoEpochMs("2026-12-22T18:00:00.123Z"))
    assertNull(parseIsoEpochMs(""))
    assertNull(parseIsoEpochMs("lixo"))
  }

  @Test
  fun resetTransportInTimerAndStopwatch() {
    assertTrue(timerModeCapabilities("timer").showTransport)
    assertTrue(timerModeCapabilities("stopwatch").showTransport)
  }
}
