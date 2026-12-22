package com.example.core

import org.json.JSONObject

/**
 * Bloco 15 — lag de cliques: diagnóstico e regras puras.
 *
 * Causas reais encontradas: (1) botões guiados desabilitados enquanto
 * havia POST pendente (clique "morto" até o ack); (2) fila ordenada
 * serializando TODOS os toques repetidos — 5 toques = 5 POSTs em fila,
 * o último só executava segundos depois; (3) sem otimista, a UI só
 * mudava no SSE de volta; (4) SSE de 1 s do timer recompunha a tela
 * inteira (revision nova a cada tick).
 *
 * Regras: toque repetido idêntico em janela curta é duplicata (ignora),
 * exceto ações relativas (nextCue/adjust/toggle: repetir é intenção);
 * só ações absolutas sem efeito colateral de sequência coalescem
 * (selecionar parte, set de lower, seek/volume/título/pause-resume de
 * vídeo, duração/modo do timer) — só a última da fila ainda não
 * enviada vai pra rede. Cena (mostrar/ocultar/nextCue), start/pause do
 * timer, adjust, toggle e settings (patch parcial) NUNCA coalescem:
 * descartar o do meio mudava a timeline (inserção/avanço), perdia o
 * armar do timer, um ajuste relativo ou um campo de settings, e o
 * undo com 2+ lowers (toggles em fila) restaurava só um.
 */
object PostCoalescing {
  const val DUPLICATE_WINDOW_MS = 400L

  /** Chave de substituição: null = ação nunca é descartada/coalescida. */
  fun coalesceKey(path: String, body: JSONObject): String? {
    val action = body.optString("action")
    return when (path) {
      "/api/action" -> if (action == "select") "scene-select" else null
      "/api/timer" ->
        when (action) {
          "setDuration", "displayMode", "autoCover" -> "timer-$action"
          else -> null // start/pause (efeito de armar) e adjust (relativo)
        }
      "/api/video" ->
        when (action) {
          "pause", "resume" -> "video-run"
          "seek" -> "video-seek"
          "volume" -> "video-volume"
          "setTitle" -> "video-title"
          else -> null // play/stop nunca coalescem
        }
      "/api/speaker" -> if (action == "set") "speaker-set" else null
      else -> null // settings é patch parcial: coalescer perdia campo
    }
  }

  fun isDuplicate(
    lastSignature: String?,
    lastAtMs: Long,
    signature: String,
    nowMs: Long,
    windowMs: Long = DUPLICATE_WINDOW_MS,
  ): Boolean = lastSignature == signature && nowMs - lastAtMs in 0 until windowMs

  fun signature(path: String, body: JSONObject): String = "$path|${body}"

  /** Ação relativa: repetir em <400 ms é intenção, não duplicata. */
  fun isRelativeAction(path: String, body: JSONObject): Boolean =
    when (path) {
      "/api/action" -> body.optString("action") == "nextCue"
      "/api/timer" -> body.optString("action") == "adjust"
      "/api/speaker" -> body.optString("action") == "toggle"
      else -> false
    }

  /**
   * Impressão do estado sem campos voláteis de tick (revision, elapsed/
   * remaining do timer rodando, elapsed da timeline rodando, posição do
   * vídeo). Igual = nada mudou além do relógio, que o LiveClock já
   * interpola — não recompõe a tela. Mudança de status (parar o
   * cronômetro no painel) NÃO é volátil: entra na impressão.
   */
  fun volatileFingerprint(json: JSONObject): String {
    val copy = JSONObject(json.toString())
    copy.remove("revision")
    copy.optJSONObject("timer")?.let { t ->
      if (t.optString("status") == "running") {
        t.remove("elapsedSeconds")
        t.remove("elapsedMillis")
        t.remove("remainingSeconds")
      }
    }
    val tl = copy.optJSONObject("operation")?.optJSONObject("timeline")
      ?: copy.optJSONObject("timeline")
    tl?.let {
      if (it.optString("phase") in setOf("running", "media")) {
        it.remove("elapsedSeconds")
        it.remove("segmentElapsedSeconds")
      }
    }
    // Seek com vídeo pausado não é tick: posição entra na impressão
    // p/ a tela atualizar; tocando, a âncora reconcilia a deriva.
    copy.optJSONObject("overlay")?.optJSONObject("video")?.let { v ->
      if (v.optBoolean("playing") || v.optBoolean("desiredPlaying")) v.remove("currentTime")
    }
    return copy.toString()
  }
}

/**
 * Ack pendente: POST confirmado com `revision` do ack só limpa quando
 * o SSE entrega estado com revisão >= ack (a UI otimista já mostrou;
 * o pendente prova que o servidor convergiu). SSE já adiantado limpa
 * na hora; timeout evita pendente eterno se o SSE cair.
 */
class PendingAckTracker {
  private val awaiting = mutableMapOf<String, Long>()

  /** Registra ack; true = continua pendente aguardando SSE. */
  fun onAck(commandId: String, ackRevision: Long, sseRevision: Long): Boolean {
    if (ackRevision <= 0L || sseRevision >= ackRevision) return false
    awaiting[commandId] = ackRevision
    return true
  }

  /** SSE chegou: devolve quantos pendentes limpar. */
  fun onSseRevision(revision: Long): Int {
    val done = awaiting.filterValues { it <= revision }.keys
    done.forEach { awaiting.remove(it) }
    return done.size
  }

  fun expire(commandId: String): Boolean = awaiting.remove(commandId) != null

  val size: Int get() = awaiting.size
}
