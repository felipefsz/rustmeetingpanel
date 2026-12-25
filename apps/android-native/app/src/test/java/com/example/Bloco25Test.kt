package com.example

import com.example.core.pendingSeekBaseSeconds
import com.example.core.relativeSeekTargetSeconds
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Bloco 25: seek ±10/15 sem efeito / slider dessincronizado.
 * O 2º toque rápido relia a âncora velha e repetia o mesmo alvo
 * absoluto (e a assinatura idêntica caía na janela de duplicata);
 * a base agora é o seek pendente por até 3 s, no alvo exato
 * (dono em loading não anda; extrapolar voltava no pouso).
 */
class Bloco25Test {
  @Test
  fun pendingSeekWinsWhileUnconfirmed() {
    // +15 pedido em t=1000 (alvo 75); 2º toque 300 ms depois parte
    // do alvo exato 75 (sem extrapolar o loading), não da âncora
    // velha (60).
    assertEquals(
      75.0,
      pendingSeekBaseSeconds(75.0, 1_000L, 1_300L, playing = true, freshPositionSeconds = 60.3),
      0.001,
    )
    // Pausado: alvo pendente exato, sem extrapolar.
    assertEquals(
      50.0,
      pendingSeekBaseSeconds(50.0, 1_000L, 2_000L, playing = false, freshPositionSeconds = 60.0),
      0.001,
    )
  }

  @Test
  fun pendingSeekExpires() {
    assertEquals(
      63.5,
      pendingSeekBaseSeconds(75.0, 1_000L, 4_001L, playing = true, freshPositionSeconds = 63.5),
      0.001,
    )
    assertEquals(
      63.5,
      pendingSeekBaseSeconds(null, 0L, 4_001L, playing = true, freshPositionSeconds = 63.5),
      0.001,
    )
  }

  @Test
  fun relativeTargetClamps() {
    assertEquals(90.0, relativeSeekTargetSeconds(75.3, 15.0, 90.0), 0.001)
    assertEquals(0.0, relativeSeekTargetSeconds(5.0, -10.0, 90.0), 0.001)
    // Duração desconhecida: sem teto.
    assertEquals(90.3, relativeSeekTargetSeconds(75.3, 15.0, 0.0), 0.001)
  }
}
