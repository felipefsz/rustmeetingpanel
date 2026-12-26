package com.example

import androidx.compose.ui.unit.dp
import com.example.ui.shell.contentNavBottomPaddingDp
import com.example.ui.shell.systemNavBottomPaddingDp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Bloco 36 (prints Samsung do Andrey + críticos): pílula inferior
 * perto da borda nos dois modos — gesto encostado na barrinha
 * (Instagram), 3 botões logo acima dos botões, sem sobrepor nenhum.
 * A fórmula anterior tinha teto de 26dp no gesto: inset de 31dp
 * punha a pílula ABAIXO do topo da nav e saltava aos 32dp; este
 * teste consagrava o erro (31→26) e foi corrigido com a fórmula.
 */
class Bloco36InsetsTest {
  @Test
  fun gesturePillHugsGestureBar() {
    // Inset visível típico do gesto: folga curta de 4dp.
    assertEquals(20.dp, systemNavBottomPaddingDp(16.dp, 10.dp))
    assertEquals(22.dp, systemNavBottomPaddingDp(18.dp, 10.dp))
    // Inset zerado (barrinha sem inset): piso de 12dp.
    assertEquals(12.dp, systemNavBottomPaddingDp(0.dp, 10.dp))
    // Inset generoso: nunca abaixo de nav+folga (antes teto 26dp
    // sobrepunha a nav com inset de 31dp).
    assertEquals(28.dp, systemNavBottomPaddingDp(24.dp, 10.dp))
    assertTrue(systemNavBottomPaddingDp(31.dp, 10.dp) > 31.dp)
    // Piso do gesto é nav+2 mesmo com minGap=0.
    assertEquals(18.dp, systemNavBottomPaddingDp(16.dp, 0.dp))
  }

  @Test
  fun navFormulaIsContinuousAcrossGestureButtonsBoundary() {
    // 31→32dp: sem salto (antes 26→38dp).
    val at31 = systemNavBottomPaddingDp(31.dp, 10.dp)
    val at32 = systemNavBottomPaddingDp(32.dp, 10.dp)
    assertTrue("31=$at31 32=$at32", at32 - at31 <= 2.dp)
    assertTrue(at32 > at31)
    // Monotônica e sempre acima da nav em toda a faixa.
    var previous = 0.dp
    for (nav in 0..56 step 2) {
      val padding = systemNavBottomPaddingDp(nav.dp, 10.dp)
      assertTrue("nav=$nav padding=$padding", padding >= previous)
      if (nav > 0) assertTrue("nav=$nav padding=$padding", padding > nav.dp)
      previous = padding
    }
  }

  @Test
  fun buttonsPillJustAboveSystemButtons() {
    // 3 botões Samsung/AOSP (~48dp): folga de 4–6dp, mesmo
    // minGap=0 (antes minGap pequeno colava nos botões).
    assertEquals(54.dp, systemNavBottomPaddingDp(48.dp, 10.dp))
    assertEquals(48.dp, systemNavBottomPaddingDp(42.dp, 12.dp))
    assertEquals(52.dp, systemNavBottomPaddingDp(48.dp, 0.dp))
    assertEquals(52.dp, systemNavBottomPaddingDp(48.dp, 2.dp))
    assertEquals(54.dp, systemNavBottomPaddingDp(48.dp, 18.dp))
  }

  @Test
  fun contentFooterKeepsFullRequestedGap() {
    // Rodapé de conteúdo separado da pílula: folga pedida inteira,
    // sem teto (scroll da conexão/legal não encolhe p/ 4–6dp).
    assertEquals(66.dp, contentNavBottomPaddingDp(48.dp, 18.dp))
    assertEquals(34.dp, contentNavBottomPaddingDp(16.dp, 18.dp))
    assertEquals(48.dp, contentNavBottomPaddingDp(48.dp, 0.dp))
  }
}
