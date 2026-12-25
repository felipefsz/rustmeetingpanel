package com.example.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp

/**
 * Quantas folhas modais estão abertas. O aviso transitório mora atrás
 * da folha (outra janela): sem isto o erro expirava em 3,5 s sem o
 * usuário nunca ver. A expiração pausa enquanto houver folha aberta.
 */
object SheetVisibility {
  var openCount by mutableIntStateOf(0)
    internal set
}

/**
 * Teto de altura da folha: no máximo 92% da tela, sem forçar altura
 * (conteúdo curto continua curto; conteúdo alto rola por dentro em
 * vez de encher a tela quicando na briga sheet × scroll aninhado).
 * Vale p/ TODA folha modal — aplicar na coluna raiz do conteúdo.
 * Também registra a folha aberta p/ o aviso não expirar atrás dela.
 */
@Composable
fun Modifier.sheetCap(): Modifier {
  val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.92f).dp
  DisposableEffect(Unit) {
    SheetVisibility.openCount++
    onDispose { SheetVisibility.openCount-- }
  }
  return this.heightIn(max = maxHeight)
}
