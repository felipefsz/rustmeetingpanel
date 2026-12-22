package com.example.core

import kotlin.math.abs

/**
 * Âncora monotônica única p/ todos os relógios da tela (card, barra
 * "No ar", timeline, mídia): o servidor manda valores inteiros e cada
 * componente ancorava na própria montagem — a fase do segundo diferia
 * até 1 s entre card/nav/timeline. Aqui a âncora é uma só e a
 * reconciliação preserva a fase: valor novo do servidor dentro da
 * tolerância NÃO reancora (só corrige quando diverge de verdade:
 * seek, pausa/retomada, troca de parte/sessão).
 */
class MonotonicAnchor {
  var key: String = ""
    private set
  private var anchorMs: Long = 0L // instante monotônico em que o valor era [baseMs]
  private var baseMs: Long = 0L
  var running: Boolean = false
    private set
  private var initialized = false

  /**
   * Reconcilia com o valor do servidor. [toleranceMs]: divergência
   * aceita sem reancorar. [neverBackwards]: mídia tocando nunca volta
   * por telemetria atrasada dentro de 2× a tolerância.
   */
  fun reconcile(
    newKey: String,
    serverValueMs: Long,
    isRunning: Boolean,
    nowMs: Long,
    toleranceMs: Long = 1_500L,
    neverBackwards: Boolean = false,
  ) {
    if (!initialized || newKey != key || isRunning != running || !isRunning) {
      // Parar (painel ou app): congela no valor interpolado local quando
      // o servidor manda só segundos inteiros truncados — antes o
      // cronômetro voltava até ~1 s ao parar e dessincronizava do
      // painel. Divergência grande = servidor manda (seek/reset).
      val freezeAtPredicted =
        initialized && newKey == key && running && !isRunning &&
          abs(serverValueMs - valueMs(nowMs)) <= toleranceMs
      key = newKey
      baseMs = if (freezeAtPredicted) valueMs(nowMs) else serverValueMs
      anchorMs = nowMs
      running = isRunning
      initialized = true
      return
    }
    val predicted = valueMs(nowMs)
    val diff = serverValueMs - predicted
    val keep =
      if (neverBackwards && diff < 0) abs(diff) <= toleranceMs * 2 else abs(diff) <= toleranceMs
    if (!keep) {
      baseMs = serverValueMs
      anchorMs = nowMs
    }
  }

  fun valueMs(nowMs: Long): Long =
    if (!initialized) 0L
    else if (running) baseMs + (nowMs - anchorMs).coerceAtLeast(0L)
    else baseMs

  /** Segundos decorridos além da base inteira do servidor (p/ pacing/overtime). */
  fun extraSeconds(serverValueSeconds: Int, nowMs: Long): Int =
    ((valueMs(nowMs) / 1000L).toInt() - serverValueSeconds).coerceAtLeast(0)
}
