package com.example.core

import kotlin.math.abs

/**
 * Inset medido das barras flutuantes (topo/rodapé) sem lag de animação.
 *
 * Regressão bloco 19: a coluna das barras ganhou `animateContentSize`
 * (No ar pílula↔expandida, miniplayer entra/sai) e o `onSizeChanged`
 * dela já alimentava, desde o bloco 16, o estado do inset que vira
 * `bottomPadding`/`topPadding` das listas. Resultado: CADA frame da
 * animação escrevia o estado e recompunha a tela inteira (aba + lista)
 * só p/ empurrar o respiro do fim da lista alguns px — a animação
 * disputava a main thread com a própria recomposição que ela gerava.
 *
 * Regra: medição que anda em passos pequenos (frame de animação)
 * só publica quando assenta (debounce no chamador); salto discreto
 * (rotação, rail↔celular, 1ª medição) publica na hora, sem esperar.
 * No repouso o inset é exatamente o medido — nada é capado, a lista
 * só para de refluir a cada frame atrás das barras glass.
 */
enum class InsetPublish {
  /** Publica já: 1ª medição ou salto discreto. */
  NOW,

  /** Passo de animação: agenda p/ quando a altura assentar. */
  SETTLE,

  /** Igual ao já publicado: cancela pendente e não recompõe. */
  IGNORE,
}

fun insetPublishDecision(
  publishedPx: Int,
  lastMeasuredPx: Int,
  measuredPx: Int,
  jumpThresholdPx: Int,
): InsetPublish =
  when {
    measuredPx == publishedPx -> InsetPublish.IGNORE
    publishedPx <= 0 -> InsetPublish.NOW
    abs(measuredPx - lastMeasuredPx) > jumpThresholdPx -> InsetPublish.NOW
    else -> InsetPublish.SETTLE
  }

/** Espera após a última medição p/ publicar o inset assentado. */
const val INSET_SETTLE_MS = 140L
