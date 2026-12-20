package com.example.ui.shell

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Camada nativa sobre o WebView (aba Mais, barra glass, banner): o toque
 * NÃO atravessa para a página atrás. Filhos continuam recebendo (passada
 * Main: filho primeiro, pai consome o resto).
 */
fun Modifier.consumeTouches(): Modifier =
  pointerInput(Unit) {
    awaitPointerEventScope {
      while (true) {
        awaitPointerEvent().changes.forEach { it.consume() }
      }
    }
  }
