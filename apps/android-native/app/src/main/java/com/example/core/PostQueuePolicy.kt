package com.example.core

import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Bloco 31 (correções dos críticos): regras puras da fila de ações.
 *
 * Timeout é decidido na EXECUÇÃO (não no toque enfileirado) e separa
 * conectar de responder: PC fora falha no connect em ~3 s; rota lenta
 * com PC vivo (salvar mídia/cântico) não é cortada pelo cap de DOWN —
 * quem limita é o timeout que o chamador pediu. O total é o teto de
 * verdade (connect+leitura), não timeout+5 s escondido no callTimeout.
 */
object PostQueuePolicy {
  data class Timeouts(val connectMs: Long, val totalMs: Long)

  /** Ação rápida (post): DOWN na execução = prova curta, total 3 s. */
  fun postTimeouts(downAtExecution: Boolean): Timeouts =
    if (downAtExecution) Timeouts(connectMs = 3_000, totalMs = 3_000)
    else Timeouts(connectMs = 5_000, totalMs = 15_000)

  /**
   * Ação lenta (operatePost): DOWN encurta só o connect. Se o PC
   * aceita a conexão, a rota tem o tempo inteiro que pediu — cortar
   * em 8 s gerava "sem conexão" falso numa rota que ia completar.
   */
  fun operateTimeouts(downAtExecution: Boolean, callerTimeoutMs: Long): Timeouts {
    val total = callerTimeoutMs.coerceAtLeast(1_000)
    val connect = if (downAtExecution) 3_000L else 5_000L
    return Timeouts(connectMs = minOf(connect, total), totalMs = total)
  }

  enum class NetworkFailure {
    /** Nem conectou: PC fora/recusando. Descarta a fila (epoch). */
    UNREACHABLE,

    /** Conectou e demorou: o PC pode ter executado. NÃO descarta fila. */
    TIMEOUT,
    OTHER,
  }

  fun classifyNetworkFailure(error: Throwable): NetworkFailure {
    var cur: Throwable? = error
    while (cur != null) {
      when (cur) {
        is ConnectException, is UnknownHostException, is NoRouteToHostException ->
          return NetworkFailure.UNREACHABLE
        is SocketTimeoutException ->
          return if (cur.message?.contains("connect", ignoreCase = true) == true) {
            NetworkFailure.UNREACHABLE
          } else {
            NetworkFailure.TIMEOUT
          }
        is InterruptedIOException -> return NetworkFailure.TIMEOUT
      }
      cur = cur.cause
    }
    return NetworkFailure.OTHER
  }

  /**
   * Rollback do otimista só pelo toque mais novo e só se o servidor
   * não entregou revisão nova por cima (SSE manda). Toque antigo que
   * falha com um mais novo na fila não desfaz o mais novo; quem
   * desfaz é o último descartado/falho, voltando à base da cadeia.
   */
  fun shouldRollback(
    postSeq: Long,
    lastPostSeq: Long,
    currentRevision: Long?,
    baseRevision: Long?,
  ): Boolean =
    postSeq == lastPostSeq && baseRevision != null && currentRevision == baseRevision

  /** Undo só some se era deste toque — falha velha não apaga undo novo. */
  fun shouldClearUndo(undoSeq: Long, postSeq: Long): Boolean =
    postSeq != 0L && undoSeq == postSeq
}
