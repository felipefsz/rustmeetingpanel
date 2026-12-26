package com.example

import com.example.core.ConnectionBanner
import com.example.network.RemoteConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bloco 36: banner de conexão sempre visível e aviso de expiração. */
class Bloco36ConnectionBannerTest {

  @Test
  fun downBannerShowsWithoutStateAfterSustainedDown() {
    // Pós-update, state ainda null: DOWN sustentado mostra banner
    // (antes só o texto discreto ao lado do IP).
    assertTrue(
      ConnectionBanner.showDownBanner(
        RemoteConnection.DOWN,
        hasState = false,
        downSustained = true,
        pairing = false,
        hasError = false,
      ),
    )
    // Entrada normal: DOWN passageiro sem state não pisca banner.
    assertFalse(
      ConnectionBanner.showDownBanner(
        RemoteConnection.DOWN,
        hasState = false,
        downSustained = false,
        pairing = false,
        hasError = false,
      ),
    )
    // Queda com reunião na tela: imediato, sem esperar sustentar.
    assertTrue(
      ConnectionBanner.showDownBanner(
        RemoteConnection.DOWN,
        hasState = true,
        downSustained = false,
        pairing = false,
        hasError = false,
      ),
    )
    // Conectado/polling/pareando/erro de sessão: sem banner.
    for (connection in
      listOf(RemoteConnection.LIVE, RemoteConnection.POLLING, RemoteConnection.CONNECTING)) {
      assertFalse(
        ConnectionBanner.showDownBanner(connection, true, true, pairing = false, hasError = false),
      )
    }
    assertFalse(
      ConnectionBanner.showDownBanner(
        RemoteConnection.DOWN,
        hasState = true,
        downSustained = true,
        pairing = true,
        hasError = false,
      ),
    )
    assertFalse(
      ConnectionBanner.showDownBanner(
        RemoteConnection.DOWN,
        hasState = true,
        downSustained = true,
        pairing = false,
        hasError = true,
      ),
    )
  }

  @Test
  fun sessionExpiryWarnsOperateWithin15MinutesOnly() {
    val nowMs = 1_800_000_000_000L
    val nowSec = nowMs / 1000
    assertEquals(
      10L,
      ConnectionBanner.sessionExpiryWarnMinutes(true, nowSec + 10 * 60, nowMs),
    )
    assertEquals(1L, ConnectionBanner.sessionExpiryWarnMinutes(true, nowSec + 30, nowMs))
    // Longe do fim, já expirado, só-ver ou sem expiração: sem aviso.
    assertNull(ConnectionBanner.sessionExpiryWarnMinutes(true, nowSec + 60 * 60, nowMs))
    assertNull(ConnectionBanner.sessionExpiryWarnMinutes(true, nowSec - 1, nowMs))
    assertNull(ConnectionBanner.sessionExpiryWarnMinutes(false, nowSec + 60, nowMs))
    assertNull(ConnectionBanner.sessionExpiryWarnMinutes(true, null, nowMs))
    // DOWN suprime a expiração: banners não empilham.
    assertNull(
      ConnectionBanner.sessionExpiryWarnMinutes(
        true, nowSec + 10 * 60, nowMs, connectionDown = true,
      ),
    )
  }
}
