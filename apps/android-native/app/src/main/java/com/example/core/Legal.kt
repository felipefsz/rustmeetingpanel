package com.example.core

/**
 * Termos/privacidade/licenças (bloco 34). Versão única compartilhada com
 * o painel (`src/web/legal.js`) e `docs/TERMS.md`: subir a versão faz o
 * aceite ser pedido de novo na primeira inicialização após a atualização,
 * como no JW Library. Texto próprio do projeto (não oficial, sem copiar
 * texto oficial); fica nos strings PT/EN.
 */
object Legal {
  const val TERMS_VERSION = "2026-12-25"

  /** true quando nunca aceitou ou aceitou uma versão anterior. */
  fun needsAcceptance(acceptedVersion: String?): Boolean =
    acceptedVersion?.trim() != TERMS_VERSION

  /** Nome do componente to licença (nomes próprios, sem tradução). */
  val licenses: List<Pair<String, String>> =
    listOf(
      "Meeting Panel (código original / original code)" to "MIT",
      "AndroidX / Jetpack Compose / Material 3 / CameraX / Media3" to "Apache-2.0",
      "Kotlin / kotlinx" to "Apache-2.0",
      "OkHttp" to "Apache-2.0",
      "ZXing core" to "Apache-2.0",
      "ML Kit Barcode Scanning" to "Google ML Kit Terms",
      "Noto Sans / Noto Serif" to "SIL OFL 1.1",
      "Slint (janela nativa do PC / PC native window)" to "Slint Royalty-free 2.0",
      "Plyr · Motion · qrcode-generator" to "MIT",
    )
}
