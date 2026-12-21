package com.example.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.unit.dp

/**
 * Tokens compartilhados painel → Android.
 *
 * Astryx (design system da Meta, MIT, beta — React/StyleX web): aqui entram
 * só os TOKENS e a anatomia (Tab Bar, TopBar, SegmentedControl, Sheet,
 * Banner, Badge), nunca o código — rodar Astryx no Android não existe e
 * depender de beta web seria risco. Os valores são os do painel
 * (DESIGN.md/ui-kit.css/mobile-kit.css), que já seguem essa anatomia.
 * Nenhuma biblioteca nova foi adicionada nesta fase (ver PARIDADE.md:
 * avaliação de Haze e outras, com licenças).
 */
object PanelSpacing {
  val xs = 5.dp
  val sm = 8.dp
  val md = 13.dp
  val lg = 18.dp
  val xl = 24.dp
}

/** Movimento do painel (motion.js/ui-kit.css): mesma curva, sem bounce. */
object PanelMotion {
  val ease = CubicBezierEasing(0.22f, 0.72f, 0.28f, 1f)
  val easeExit = CubicBezierEasing(0.55f, 0f, 0.75f, 0.25f)
  const val QUICK_MS = 150
  const val STANDARD_MS = 240
  const val SCENE_MS = 460
  const val EXIT_MS = 300
  const val DIALOG_EXIT_MS = 180
}

/** Raios DESIGN.md: editorial/controle/flutuante/diálogo/pílula. */
object PanelRadius {
  val editorial = 2.dp
  val control = 4.dp
  val floating = 8.dp
  val dialog = 12.dp
  val pill = 999.dp
  // Card = diálogo (12), botão = flutuante/elemento (8): escala do painel
  // 2/4/8/12/999, sem raio fora dela (bloco 6).
  val card = 12.dp
  val button = 8.dp
}
