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

/**
 * Offset relógio-do-servidor − relógio-do-aparelho, aprendido dos
 * `serverNow` que acompanham cada snapshot. O candidato de cada
 * amostra é `serverNow − paredeNaRecepção` = offset verdadeiro menos
 * o trânsito; o MAIOR candidato é o de menor trânsito (LAN: poucos
 * ms), então ele vence e fica. Salto > 5 s = relógio de um dos lados
 * mudou: reaprende do zero. Sem isto o app ancorava na amostra
 * `elapsedMillis` já velha do trânsito+render e ficava 1–2 s atrás
 * do painel (que usa startedAt no mesmo PC).
 */
class ServerOffsetEstimator {
  var offsetMs: Long? = null
    private set

  fun observe(serverNowMs: Long, wallReceiptMs: Long) {
    if (serverNowMs <= 0L) return
    val candidate = serverNowMs - wallReceiptMs
    val current = offsetMs
    offsetMs =
      when {
        current == null -> candidate
        abs(candidate - current) > 5_000L -> candidate
        candidate > current -> candidate
        else -> current
      }
  }

  /** Elapsed verdadeiro agora p/ um startedAt do servidor, ou null. */
  fun elapsedMs(startedAtEpochMs: Long, wallNowMs: Long): Long? =
    offsetMs?.let { wallNowMs + it - startedAtEpochMs }
}

/** ISO-8601 do servidor (com fração/offset) → epoch ms, ou null. */
fun parseIsoEpochMs(iso: String): Long? =
  runCatching { java.time.Instant.parse(iso).toEpochMilli() }
    .recoverCatching { java.time.OffsetDateTime.parse(iso).toInstant().toEpochMilli() }
    .getOrNull()
