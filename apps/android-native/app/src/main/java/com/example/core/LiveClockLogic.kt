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
  private var lastSampleKey: String = ""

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
    sampleKey: String = "",
    exactWhenStopped: Boolean = false,
  ) {
    // Mesma amostra (telemetryAt+seekRevision) tocando: a âncora já
    // interpola a partir dela — reancorar na base velha só volta o
    // relógio (bug do slider de volume: evento com posição/telemetryAt
    // antigos jogava a minutagem p/ trás). Seek do servidor muda a
    // chave e passa; seek otimista p/ frente (base maior) também.
    if (
      sampleKey.isNotEmpty() && sampleKey == lastSampleKey && initialized &&
        newKey == key && isRunning && running &&
        serverValueMs <= valueMs(nowMs) + toleranceMs
    ) {
      return
    }
    if (sampleKey.isNotEmpty()) lastSampleKey = sampleKey
    if (!initialized || newKey != key || isRunning != running || !isRunning) {
      // Parar (painel ou app): congela no valor interpolado local quando
      // o servidor manda só segundos inteiros truncados — antes o
      // cronômetro voltava até ~1 s ao parar e dessincronizava do
      // painel. Divergência grande = servidor manda (seek/reset).
      // exactWhenStopped (mídia): o servidor manda a posição
      // pausada em ms exatos (âncora congelada no comando + sync
      // do dono) — congelar no previsto local deixava o app até
      // ~tolerância fora do painel/overlay no pause. Timer segue
      // no previsto (servidor trunca p/ segundos inteiros).
      val freezeAtPredicted =
        !exactWhenStopped && initialized && newKey == key && running && !isRunning &&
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
 * `serverNow` que acompanham cada snapshot (observado na recepção do
 * SSE, não depois do parse). O candidato de cada amostra é
 * `serverNow − paredeNaRecepção` = offset verdadeiro menos o trânsito;
 * o MAIOR candidato da janela de ~60 s é o de menor trânsito (LAN:
 * poucos ms) e vence até expirar da janela. Salto > 5 s = relógio de um dos lados
 * mudou: reaprende do zero. Sem isto o app ancorava na amostra
 * `elapsedMillis` já velha do trânsito+render e ficava 1–2 s atrás
 * do painel (que usa startedAt no mesmo PC).
 */
class ServerOffsetEstimator {
  var offsetMs: Long? = null
    private set

  // Janela de decaimento ~60 s: o melhor candidato (menor trânsito)
  // expira em vez de ficar p/ sempre — rota/clock drift mudam e um
  // offset velho demais ancorava o timer fora do painel.
  private val samples = ArrayDeque<Pair<Long, Long>>() // (candidato, paredeRecepção)

  // Salto p/ TRÁS pendente: 1 amostra lenta (trânsito enorme) imita
  // relógio que voltou; só 2 amostras consistentes reaprendem.
  private var pendingBackwardMs: Long? = null

  fun observe(serverNowMs: Long, wallReceiptMs: Long) {
    if (serverNowMs <= 0L) return
    val candidate = serverNowMs - wallReceiptMs
    val current = offsetMs
    if (current != null && candidate < current - 5_000L) {
      val pending = pendingBackwardMs
      if (pending == null || abs(candidate - pending) > 1_000L) {
        pendingBackwardMs = candidate
        return // amostra isolada não derruba o offset aprendido
      }
      pendingBackwardMs = null
      samples.clear() // salto p/ trás confirmado: reaprende
    } else {
      pendingBackwardMs = null
      if (current != null && candidate > current + 5_000L) {
        samples.clear() // salto p/ frente não é trânsito: reaprende já
      }
    }
    samples.addLast(candidate to wallReceiptMs)
    while (samples.isNotEmpty() && wallReceiptMs - samples.first().second > WINDOW_MS) {
      samples.removeFirst()
    }
    offsetMs = samples.maxOfOrNull { it.first }
  }

  /** Elapsed verdadeiro agora p/ um startedAt do servidor, ou null. */
  fun elapsedMs(startedAtEpochMs: Long, wallNowMs: Long): Long? =
    offsetMs?.let { wallNowMs + it - startedAtEpochMs }

  /** Relógio do servidor estimado num instante de parede local. */
  fun serverNowMs(wallMs: Long): Long? = offsetMs?.let { wallMs + it }

  companion object {
    const val WINDOW_MS = 60_000L
  }
}

/** ISO-8601 do servidor (com fração/offset) → epoch ms, ou null. */
fun parseIsoEpochMs(iso: String): Long? =
  runCatching { java.time.Instant.parse(iso).toEpochMilli() }
    .recoverCatching { java.time.OffsetDateTime.parse(iso).toInstant().toEpochMilli() }
    .getOrNull()

/**
 * Tempos EXATOS do servidor/painel (store.rs refresh_timer_fields +
 * panel.js timerDisplayText): restante = duração − floor(elapsed/1s),
 * divisão inteira ANTES de subtrair. (duração*1000 − elapsedMs)/1000
 * truncava 1 s a mais: decorrido 10.200 ms de 300 s mostrava 289 em
 * vez de 290 — app sempre 1 s atrás do painel/comentários.
 */
fun timerRemainingSeconds(durationSeconds: Int, elapsedMs: Long): Int =
  durationSeconds - Math.floorDiv(elapsedMs, 1000L).toInt()

/** Cronômetro (comentários iniciais/finais idem): floor(elapsed/1s). */
fun stopwatchSeconds(elapsedMs: Long): Int =
  Math.floorDiv(elapsedMs, 1000L).toInt().coerceAtLeast(0)

/**
 * Extrapolar a posição só com reprodução CONFIRMADA pelo dono do
 * áudio (playing + status "playing"), igual ao painel
 * (panel.js videoPositionNow). O servidor marca playing=true já no
 * comando, com status "loading" até o overlay carregar: extrapolar
 * nesse intervalo fazia a âncora nascer adiantada pelo tempo de
 * carga do overlay (medido: +400 ms permanentes, mantidos pela
 * tolerância neverBackwards) e o player perseguia a posição errada.
 */
fun mediaExtrapolates(playing: Boolean, status: String): Boolean =
  playing && status == "playing"

/**
 * Base da âncora de mídia: posição da amostra (currentTime @
 * telemetryAt) envelhecida até o relógio do servidor na recepção,
 * clamp 0..6 s (telemetria velha não projeta além). Só com
 * reprodução confirmada ([mediaExtrapolates]): pausado/loading/
 * desired a posição é a da amostra, como no painel.
 */
fun mediaAnchorBaseMs(
  currentTimeSeconds: Double,
  telemetryAtMs: Long,
  serverNowMs: Long,
  playing: Boolean,
): Long {
  val base = (currentTimeSeconds * 1000.0).toLong()
  if (!playing || telemetryAtMs <= 0L || serverNowMs <= 0L) return base
  return base + (serverNowMs - telemetryAtMs).coerceIn(0L, 6_000L)
}

/**
 * Correção suave do ExoPlayer rumo à âncora (mudo: inaudível):
 * deadband 80 ms, nudge 2–8% proporcional à deriva (player − alvo),
 * mesma forma do preview do painel (previewSyncRate) com teto
 * maior. Antes: deadband 150 ms e teto 5% com seek só > 1,5 s —
 * deriva de ~1 s (buffer inicial) levava ~20 s p/ convergir e
 * passava do ponto perseguindo âncora adiantada. Seek p/ deriva
 * > 600 ms, igual ao limiar do seguidor no painel.
 */
fun playbackSpeedForDrift(driftMs: Long): Float {
  if (abs(driftMs) <= 250L) return 1.0f
  // Piso 3% já acima do deadband (crítico UX: 600 ms a 8% puro
  // ainda levava ~7 s); quantizado em passos de 1% p/ não trocar a
  // velocidade a cada tick em decoder fraco (judder).
  val raw = (0.02f + abs(driftMs) / 10_000.0f).coerceIn(0.03f, 0.08f)
  val nudge = kotlin.math.round(raw * 100f) / 100f
  return if (driftMs > 0) 1.0f - nudge else 1.0f + nudge
}

/** Deriva (ms) acima da qual o seguidor busca em vez de acelerar. */
const val MEDIA_SEEK_DRIFT_MS = 600L

/**
 * Base p/ seek relativo (±10/15 s): o seek que este aparelho acabou
 * de pedir e o servidor ainda não confirmou vence a posição fresca
 * por até 3 s, no alvo EXATO (sem extrapolar): o dono ainda está
 * buscando/carregando (servidor em "loading", âncora congelada no
 * alvo) — extrapolar pelo tempo de espera adiantava o app e a
 * confirmação puxava o slider p/ trás. Sem isto o 2º toque rápido
 * relia a posição da composição/âncora velha e repetia o MESMO alvo
 * absoluto — avançar/retroceder "sem efeito". Confirmado ou expirado,
 * vale a posição fresca da âncora.
 */
fun pendingSeekBaseSeconds(
  pendingPositionSeconds: Double?,
  pendingAtMs: Long,
  nowMs: Long,
  playing: Boolean,
  freshPositionSeconds: Double,
): Double {
  if (pendingPositionSeconds == null) return freshPositionSeconds
  val ageMs = nowMs - pendingAtMs
  if (ageMs < 0L || ageMs > 3_000L) return freshPositionSeconds
  return pendingPositionSeconds
}

/** Alvo absoluto de seek relativo, clamp 0..duração (0 = desconhecida). */
fun relativeSeekTargetSeconds(
  baseSeconds: Double,
  deltaSeconds: Double,
  durationSeconds: Double,
): Double {
  val target = (baseSeconds + deltaSeconds).coerceAtLeast(0.0)
  return if (durationSeconds > 0) target.coerceAtMost(durationSeconds) else target
}
