package com.example.core

import org.json.JSONArray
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
   * Impressão do estado sem campos voláteis de tick (revision/serverNow,
   * elapsed/remaining do timer rodando, elapsed da timeline rodando,
   * posição/telemetryAt do vídeo tocando). Igual = nada mudou além do
   * relógio, que o LiveClock já interpola — não parseia nem recompõe.
   * Mudança de status (parar o cronômetro no painel) NÃO é volátil.
   * Hash FNV-1a caminhando o JSON, sem copiar/serializar o state
   * inteiro a cada tick (antes JSONObject(json.toString()) na main).
   */
  fun volatileFingerprint(json: JSONObject): String {
    var hash = -3750763034362895579L // FNV-1a 64 offset basis
    fun mix(text: String) {
      for (c in text) {
        hash = hash xor c.code.toLong()
        hash *= 1099511628211L
      }
      hash = hash xor 0xFFL
      hash *= 1099511628211L
    }
    fun walk(value: Any?, path: String) {
      when (value) {
        null, JSONObject.NULL -> mix("null")
        is JSONObject -> {
          val timerRunning =
            path == "timer" && value.optString("status") == "running"
          val timelineRunning =
            (path == "operation.timeline" || path == "timeline") &&
              value.optString("phase") in setOf("running", "media")
          val videoPlaying =
            path == "overlay.video" &&
              (value.optBoolean("playing") || value.optBoolean("desiredPlaying"))
          mix("{")
          val keys = value.keys().asSequence().sorted().toList()
          for (key in keys) {
            val volatile =
              (path.isEmpty() && (key == "revision" || key == "serverNow")) ||
                (timerRunning &&
                  key in setOf("elapsedSeconds", "elapsedMillis", "remainingSeconds")) ||
                (timelineRunning && key in setOf("elapsedSeconds", "segmentElapsedSeconds")) ||
                // Seek com vídeo pausado não é tick: posição entra;
                // tocando, a âncora reconcilia a deriva.
                (videoPlaying && key in setOf("currentTime", "telemetryAt"))
            if (volatile) continue
            mix(key)
            walk(value.opt(key), if (path.isEmpty()) key else "$path.$key")
          }
          mix("}")
        }
        is JSONArray -> {
          mix("[")
          for (i in 0 until value.length()) walk(value.opt(i), path)
          mix("]")
        }
        else -> mix(value.toString())
      }
    }
    walk(json, "")
    return hash.toString(16)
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
