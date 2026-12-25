package com.example

import java.io.File
import kotlin.math.hypot
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bloco 26: ícone adaptive sem corte + dicas Compose/CLI atuais. */
class Bloco26Test {
  @Test
  fun launcherArtFitsRoundMask() {
    // Arte original 66x58dp (x 21..87, y 24,96..83,04 em viewport 108).
    // Máscara redonda: círculo r=36dp centrado em 54,54 na janela visível
    // 72dp. O canto da arte precisa ficar dentro do círculo, senão corta.
    for (name in listOf("ic_launcher_foreground", "ic_launcher_monochrome")) {
      val xml = File("src/main/res/drawable/$name.xml").readText()
      val scale = Regex("""scaleX="([0-9.]+)"""").find(xml)!!.groupValues[1].toDouble()
      val corner = hypot(33.0 * scale, 29.04 * scale)
      assertTrue("$name canto $corner >= raio 36 da máscara redonda", corner <= 35.5)
      assertTrue("$name pequeno demais", 66.0 * scale >= 50.0)
    }
  }
}
