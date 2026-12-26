package com.example.network

import android.webkit.CookieManager
import androidx.annotation.StringRes
import com.example.R
import com.example.core.PostQueuePolicy
import com.example.core.RemoteSession
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.min
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** Falha de rede/HTTP do servidor do PC. [status] 0 = sem resposta (rede).
 *  Mensagem do app via [messageRes] (UI resolve no idioma escolhido);
 *  [message] cru só quando veio do PC (texto do servidor). */
class RemoteApiException(
  val status: Int,
  val errorCode: String = "",
  message: String,
  cause: Throwable? = null,
  @StringRes val messageRes: Int = 0,
  val messageArg: Any? = null,
) : IOException(message, cause) {
  val isUnauthorized: Boolean
    get() = status == 401 || status == 403

  /** Nem conectou (PC fora): só isto descarta a fila de toques. */
  val isUnreachable: Boolean
    get() = status == 0 && errorCode == "unreachable"
}

data class RemoteResponse(
  val status: Int,
  val body: JSONObject?,
)

enum class RemoteConnection {
  CONNECTING,
  /** SSE vivo (evento recebido). */
  LIVE,
  /** SSE caído, state vindo do polling de fallback. */
  POLLING,
  DOWN,
}

/** Um evento SSE já montado (`event:` + `data:` multilinha). */
internal data class SseEvent(val name: String, val data: String)

/**
 * Parser SSE linha a linha (spec WHATWG, enxuto): `event:`/`data:` (várias
 * linhas `data:` juntam com `\n`), comentário `:`, linha em branco despacha,
 * `id:`/`retry:` ignorados. Sem `event:` o nome é "message".
 */
internal class SseParser {
  private var name = ""
  private val data = StringBuilder()

  fun feed(rawLine: String): SseEvent? {
    val line = rawLine.removeSuffix("\r")
    if (line.isEmpty()) {
      if (data.isEmpty() && name.isEmpty()) return null
      val event = SseEvent(name.ifEmpty { "message" }, data.toString())
      name = ""
      data.setLength(0)
      return event
    }
    if (line.startsWith(":")) return null
    val colon = line.indexOf(':')
    val field = if (colon >= 0) line.substring(0, colon) else line
    var value = if (colon >= 0) line.substring(colon + 1) else ""
    if (value.startsWith(" ")) value = value.substring(1)
    when (field) {
      "event" -> name = value.trim()
      "data" -> {
        if (data.isNotEmpty()) data.append('\n')
        data.append(value)
      }
    }
    return null
  }
}

/**
 * Cliente nativo (sem WebView) da API do servidor Rust na LAN
 * (`http://<host>:9387`, só IPv4 privado — mesma guarda do [TargetResolver]).
 *
 * Sessão: o cookie `meetingpanel_session` mora no [CookieManager] (mesma
 * origem do WebView, então pareamento antigo continua valendo e o
 * [AndroidSessionCookieStore] lê/remove). [claimPair] grava o `Set-Cookie`
 * da resposta; as demais chamadas mandam o cookie lido do store.
 *
 * Um coletor de [events] por vez (o [connection] reflete esse coletor).
 */
class RemoteApi(
  private val cookieStore: SessionCookieStore = AndroidSessionCookieStore(),
  client: OkHttpClient? = null,
  /** Grava um `Set-Cookie` p/ a origem do host; injetável p/ teste. */
  private val cookieWriter: (host: String, setCookie: String) -> Unit =
    { host, setCookie ->
      val origin = "http://$host:${TargetResolver.SERVER_PORT}"
      runCatching {
        val cm = CookieManager.getInstance()
        cm.setCookie(origin, setCookie)
        cm.flush()
      }
    },
) {
  private val baseClient: OkHttpClient =
    (client ?: OkHttpClient.Builder().build()).newBuilder()
      .followRedirects(false)
      .followSslRedirects(false)
      .retryOnConnectionFailure(false)
      .connectTimeout(5, TimeUnit.SECONDS)
      .build()

  private val _connection = MutableStateFlow(RemoteConnection.DOWN)
  val connection: StateFlow<RemoteConnection> = _connection.asStateFlow()

  private val activeEventsCall = AtomicReference<Call?>(null)
  // Última expiração gravada no cookie por host: fetchSession roda a
  // cada 60 s e só regrava (flush) quando a expiração AUMENTA.
  private val cookieExpiryByHost = java.util.concurrent.ConcurrentHashMap<String, Long>()
  // Geração do coletor de events(): o awaitClose de um coletor antigo
  // (restart por lifecycle/erro) não pode derrubar o LIVE do novo.
  private val eventsGeneration = AtomicInteger(0)
  private val reconnectSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

  /**
   * Prova de vida do STATE fora do SSE: só o fetchState (ressync de
   * 30 s/polling) levanta DOWN/CONNECTING velho p/ POLLING. POST/
   * sessão/fetchJson com sucesso NÃO levantam: mascarava SSE morto
   * com selo "PC responde" e state congelado (crítico bloco 31) —
   * a ação já tenta sempre, não precisa do flag p/ ser enviada.
   * Nunca rebaixa LIVE.
   */
  private fun noteReachable() {
    _connection.update {
      if (it == RemoteConnection.LIVE) it else RemoteConnection.POLLING
    }
  }

  /** Interrompe o backoff ou socket SSE atual e força nova tentativa imediata. */
  fun forceReconnect() {
    activeEventsCall.get()?.cancel()
    reconnectSignal.tryEmit(Unit)
  }

  // Ritmos do fallback/reconnect (remote.html); vars internas p/ teste rápido.
  internal var pollIntervalMs: Long = 3_000
  internal var initialBackoffMs: Long = 1_000
  internal var maxBackoffMs: Long = 30_000
  internal var jitter: Boolean = true

  /**
   * `POST /api/pair/claim {token, deviceName}` — o papel vem do token (o PC
   * escolheu ao gerar o QR). Sucesso grava o cookie de sessão no
   * CookieManager e devolve a sessão (papel + expiração).
   */
  suspend fun claimPair(
    host: String,
    token: String,
    deviceName: String = "",
  ): Result<RemoteSession> {
    val body =
      JSONObject()
        .put("token", token.trim())
        .put("deviceName", deviceName.trim().ifEmpty { "Phone" })
    return runCatching {
      val (response, setCookies) = execute(host, "/api/pair/claim", body, sendCookie = false)
      val json = response.body ?: JSONObject()
      if (response.status !in 200..299 || !json.optBoolean("ok", false)) {
        throw errorFrom(response.status, json)
      }
      val session = RemoteSession.parse(json)
      val bodyToken = json.optString("sessionToken")
      val cookieToken =
        setCookies.firstNotNullOfOrNull { sessionCookieValue(it) }.orEmpty()
      val sessionToken = bodyToken.ifEmpty { cookieToken }
      // Corpo e Set-Cookie divergindo, ou token fora do charset do
      // servidor (hex): falha fechado SEM tocar no store — escolher um
      // dos dois ou interpolar cru no cookie (`; Domain=...`) trocaria
      // a credencial em silêncio; a sessão atual fica preservada.
      if (
        (bodyToken.isNotEmpty() && cookieToken.isNotEmpty() && bodyToken != cookieToken) ||
          (sessionToken.isNotEmpty() &&
            !sessionToken.all { it.isLetterOrDigit() || it in "-._~" })
      ) {
        throw RemoteApiException(
          0,
          "cookie",
          "pairing cookie mismatch",
          messageRes = R.string.err_pairing_cookie,
        )
      }
      val cookies =
        setCookies.ifEmpty {
          // Servidor antigo sem Set-Cookie: monta do sessionToken do corpo.
          if (sessionToken.isEmpty()) {
            emptyList()
          } else {
            val ttl =
              session.expiresAtEpochSec?.let { it - System.currentTimeMillis() / 1000 }
            listOf(
              "meetingpanel_session=$sessionToken; Path=/; HttpOnly; SameSite=Lax" +
                (ttl?.takeIf { it > 0 }?.let { "; Max-Age=$it" } ?: ""),
            )
          }
        }
      cookies.forEach { cookieWriter(host, it) }
      // Confirma que o cookie NOVO gravou — não basta "algum cookie":
      // aparelho já pareado só-ver que re-pareia como operador e cuja
      // escrita se perde mantinha o cookie view velho; a sessão do
      // claim (operate) montava UI de operador com credencial view, a
      // revalidação virava view e operar caía em "Somente leitura
      // neste aparelho.". Exige o token novo como ÚNICO
      // meetingpanel_session no store (duplicado: o servidor lê o
      // primeiro); divergiu, limpa o velho e regrava do sessionToken.
      fun storedSessionTokens(): List<String> =
        cookieStore.getCookieHeader(host)
          ?.split(';')
          ?.mapNotNull { sessionCookieValue(it) }
          ?: emptyList()
      if (sessionToken.isEmpty() || storedSessionTokens() != listOf(sessionToken)) {
        if (sessionToken.isNotEmpty()) {
          cookieStore.clearSessionCookies(host)
          val ttl =
            session.expiresAtEpochSec?.let { it - System.currentTimeMillis() / 1000 }
          cookieWriter(
            host,
            "meetingpanel_session=$sessionToken; Path=/; HttpOnly; SameSite=Lax" +
              (ttl?.takeIf { it > 0 }?.let { "; Max-Age=$it" } ?: ""),
          )
        }
        if (sessionToken.isEmpty() || storedSessionTokens() != listOf(sessionToken)) {
          throw RemoteApiException(
            0,
            "cookie",
            "pairing cookie not saved",
            messageRes = R.string.err_pairing_cookie,
          )
        }
      }
      session.expiresAtEpochSec?.let { cookieExpiryByHost[host] = it }
      session
    }.recoverCatching { throw it.asRemoteApiException() }
  }

  /**
   * `GET /api/session` — papel/expiração do aparelho (ou local).
   * O servidor reemite o cookie com a expiração (renovação deslizante
   * do operar, bloco 36): sem regravar, o Max-Age do pareamento apaga
   * no aparelho uma sessão que o PC já renovou e a atualização do
   * app/servidor parece "perder o pareamento".
   *
   * O `Set-Cookie` NUNCA é aceito verbatim (crítico eng. bloco 36):
   * um PC comprometido/falso na LAN poderia trocar a credencial,
   * apagar o cookie (Max-Age=0) ou alargar escopo (Domain/Path).
   * Só vale se for ÚNICO e o token for idêntico ao já guardado; o
   * cookie é remontado localmente (Path=/ HttpOnly SameSite=Lax) com
   * Max-Age derivado do `sessionExpiresAt` do corpo, teto de 30 d.
   * Divergente, duplicado, Max-Age≤0 ou expiração vencida: ignora.
   * E só regrava (flush) quando a expiração aumenta.
   */
  suspend fun fetchSession(host: String): Result<RemoteSession> =
    runCatching {
      val (response, setCookies) = execute(host, "/api/session", body = null)
      val json = response.body ?: JSONObject()
      if (response.status !in 200..299) throw errorFrom(response.status, json)
      val session = RemoteSession.parse(json)
      storeRenewedSessionCookie(host, setCookies, session.expiresAtEpochSec)
      session
    }.recoverCatching { throw it.asRemoteApiException() }

  private fun storeRenewedSessionCookie(
    host: String,
    setCookies: List<String>,
    expiresAtEpochSec: Long?,
  ) {
    val expiresAt = expiresAtEpochSec ?: return
    val stored =
      cookieStore.getCookieHeader(host)
        ?.split(';')
        ?.mapNotNull { sessionCookieValue(it) }
        ?: emptyList()
    if (stored.size != 1) return // sem guardado ou duplicado: não mexe
    val token = stored.single()
    if (!token.all { it.isLetterOrDigit() || it in "-._~" }) return
    val offered = setCookies.filter { sessionCookieValue(it) != null }
    if (offered.size != 1) return // duplicado/ausente: ignora
    val cookie = offered.single()
    if (sessionCookieValue(cookie) != token) return // divergente: ignora
    // Max-Age presente precisa ser único e positivo; o valor em si é
    // descartado (quem manda é o sessionExpiresAt, com teto local).
    val maxAges =
      cookie.split(';').drop(1).map { it.trim() }
        .filter { it.startsWith("Max-Age=", ignoreCase = true) }
        .map { it.substringAfter('=').trim().toLongOrNull() }
    if (maxAges.size > 1 || maxAges.any { it == null || it <= 0L }) return
    val maxAge =
      (expiresAt - System.currentTimeMillis() / 1000)
        .coerceAtMost(30L * 24 * 60 * 60)
    if (maxAge <= 0L) return
    val known = cookieExpiryByHost[host]
    if (known != null && expiresAt <= known) return // flush só se aumentou
    cookieWriter(
      host,
      "meetingpanel_session=$token; Path=/; HttpOnly; SameSite=Lax; Max-Age=$maxAge",
    )
    cookieExpiryByHost[host] = expiresAt
  }

  /**
   * `GET /api/state` — state completo (operate) ou projeção view (só-ver).
   * Lança [RemoteApiException] em HTTP != 200 ou falha de rede.
   */
  suspend fun fetchState(host: String): JSONObject {
    val (response, _) =
      try {
        execute(host, "/api/state", body = null)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Throwable) {
        throw e.asRemoteApiException()
      }
    val json = response.body
    if (response.status !in 200..299 || json == null) {
      throw errorFrom(response.status, json ?: JSONObject())
    }
    noteReachable()
    return json
  }

  /** GET JSON genérico (`/api/preflight`, `/api/song-catalog`, `/api/calendar`). */
  suspend fun fetchJson(host: String, path: String): Result<JSONObject> =
    runCatching {
      val (response, _) = execute(host, path, body = null)
      val json = response.body ?: JSONObject()
      if (response.status !in 200..299) throw errorFrom(response.status, json)
      json
    }.recoverCatching { throw it.asRemoteApiException() }

  /**
   * POST JSON genérico (`/api/action`, `/api/video`, `/api/timer`,
   * `/api/speaker`, ...). Sucesso = 2xx com status+corpo; falha =
   * [RemoteApiException] com status, `errorCode` e mensagem do servidor.
   */
  suspend fun post(
    host: String,
    path: String,
    body: JSONObject,
    timeoutMs: Long = 15_000,
    connectTimeoutMs: Long = minOf(5_000L, timeoutMs),
  ): Result<RemoteResponse> =
    runCatching {
      val (response, _) =
        execute(host, path, body, timeoutMs = timeoutMs, connectTimeoutMs = connectTimeoutMs)
      if (response.status !in 200..299) {
        throw errorFrom(response.status, response.body ?: JSONObject())
      }
      response
    }.recoverCatching { throw it.asRemoteApiException() }

  /**
   * Stream de state: SSE `GET /api/events` com reconnect/backoff e polling
   * interno de `/api/state` enquanto o SSE está caído (mesma política do
   * remote.html: ping a cada 15 s, ~35 s de silêncio = stream congelado).
   *
   * Emite o JSONObject do state (evento `state` ou polling, sem repetir a
   * mesma `revision` vinda do polling). Evento `video` (telemetria) vem
   * como `{"_event":"video","revision":N,"video":{...}}`; `ping` não emite,
   * só prova vida. Nunca completa sozinho: cancele o coletor p/ parar.
   */
  fun events(host: String): Flow<JSONObject> = channelFlow {
    if (!TargetResolver.isPrivateIpv4(host)) {
      _connection.value = RemoteConnection.DOWN
      awaitClose { }
      return@channelFlow
    }
    val generation = eventsGeneration.incrementAndGet()
    val activeCall = activeEventsCall
    val lastRevision = AtomicLong(Long.MIN_VALUE)
    val pollingJob = AtomicReference<Job?>(null)

    fun stopPolling() {
      pollingJob.getAndSet(null)?.cancel()
    }

    fun startPolling() {
      if (pollingJob.get()?.isActive == true) return
      pollingJob.set(launch {
        // Polling adaptativo (bateria): mudança = ritmo base; state
        // parado/PC fora = espaça até 4×. SSE é o caminho normal.
        var idleRounds = 0
        while (isActive) {
          val state = runCatching { fetchState(host) }.getOrNull()
          var changed = false
          if (state != null) {
            // Atômico e só o coletor vigente: polling antigo/atrasado
            // não rebaixa o LIVE do SSE nem fala pelo coletor novo.
            if (eventsGeneration.get() == generation) {
              _connection.update {
                if (it == RemoteConnection.LIVE) it else RemoteConnection.POLLING
              }
            }
            val revision = state.optLong("revision", Long.MIN_VALUE)
            // Só avança: polling atrasado nunca regride state vindo do SSE.
            if (revision > lastRevision.get()) {
              lastRevision.set(revision)
              trySend(state)
              changed = true
            }
          } else {
            // Atômico: não rebaixa um LIVE que o SSE acabou de marcar.
            if (eventsGeneration.get() == generation) {
              _connection.update {
                if (it == RemoteConnection.LIVE) it else RemoteConnection.DOWN
              }
            }
          }
          // Falha não é ociosidade: tenta de novo no ritmo base, senão
          // um tropeço único deixava DOWN (ação recusada) por até 24 s
          // com o PC de volta. Só state parado espaça (bateria).
          idleRounds =
            when {
              changed || state == null -> 0
              else -> (idleRounds + 1).coerceAtMost(3)
            }
          delay(pollIntervalMs * (1L shl idleRounds))
        }
      })
    }

    val streamJob = launch(Dispatchers.IO) {
      var backoff = initialBackoffMs
      while (isActive && eventsGeneration.get() == generation) {
        if (pollingJob.get()?.isActive != true) {
          _connection.value = RemoteConnection.CONNECTING
        }
        val received = AtomicReference(false)
        var call: Call? = null
        try {
          val request = requestBuilder(host, "/api/events")
            .header("Accept", "text/event-stream")
            .get()
            .build()
          // Ping a cada 15 s: 40 s sem linha = stream congelado, reconecta.
          call =
            baseClient.newBuilder()
              .readTimeout(40, TimeUnit.SECONDS)
              .build()
              .newCall(request)
          // Só o vigente publica a chamada: um coletor antigo não
          // rouba o alvo do forceReconnect/awaitClose do novo.
          if (eventsGeneration.get() == generation) activeCall.set(call)
          call.execute().use { response ->
            if (!response.isSuccessful) {
              throw errorFrom(
                response.code,
                parseJson(runCatching { response.body?.string() }.getOrNull()) ?: JSONObject(),
              )
            }
            val source = response.body?.source() ?: throw IOException("SSE sem corpo")
            val parser = SseParser()
            while (isActive) {
              val line = source.readUtf8Line() ?: break // EOF: reconecta
              val event = parser.feed(line) ?: continue
              stopPolling()
              if (eventsGeneration.get() == generation) {
                _connection.value = RemoteConnection.LIVE
              }
              // Backoff só reseta com evento PARSEADO: ping/lixo + EOF
              // em loop não pode reconectar a cada 1 s p/ sempre.
              when (event.name) {
                "state" -> parseJson(event.data)?.let { state ->
                  received.set(true)
                  backoff = initialBackoffMs
                  lastRevision.set(state.optLong("revision", lastRevision.get()))
                  trySend(state)
                }
                "video" -> parseJson(event.data)?.let { payload ->
                  received.set(true)
                  backoff = initialBackoffMs
                  payload.put("_event", "video")
                  trySend(payload)
                }
                // "ping" e desconhecidos: só atividade (watchdog acima).
              }
            }
          }
        } catch (e: CancellationException) {
          throw e
        } catch (_: Throwable) {
          // Rede/HTTP/timeout do watchdog: cai p/ polling + reconnect.
        } finally {
          // CAS: o finally do coletor antigo não apaga a chamada
          // que o novo já publicou.
          call?.let { activeCall.compareAndSet(it, null) }
        }
        if (!isActive || eventsGeneration.get() != generation) break
        _connection.update {
          if (it == RemoteConnection.LIVE) RemoteConnection.DOWN else it
        }
        startPolling()
        val reconnectedNow = withTimeoutOrNull(withJitter(backoff)) {
          reconnectSignal.first()
        } != null
        backoff =
          if (reconnectedNow) initialBackoffMs
          else if (!received.get()) min(backoff * 2, maxBackoffMs)
          else backoff
      }
    }

    awaitClose {
      // Só o coletor vigente cancela a chamada e marca DOWN; um antigo
      // fechando depois do restart não derruba o stream novo.
      if (eventsGeneration.get() == generation) {
        activeCall.get()?.cancel()
        _connection.value = RemoteConnection.DOWN
      }
      streamJob.cancel()
      stopPolling()
    }
  }

  private fun withJitter(ms: Long): Long =
    if (jitter) (ms * (0.8 + Random.nextDouble() * 0.4)).toLong() else ms

  private fun requestBuilder(
    host: String,
    path: String,
    sendCookie: Boolean = true,
  ): Request.Builder {
    require(TargetResolver.isPrivateIpv4(host)) { "host fora da LAN: $host" }
    require(path.startsWith("/") && !path.startsWith("//")) { "path inválido: $path" }
    val builder = Request.Builder().url("http://$host:${TargetResolver.SERVER_PORT}$path")
    // Cookie em TODA chamada autenticada, inclusive o SSE: sem ele o
    // servidor responde 401 em /api/events, o stream nunca fica LIVE
    // e o estado vinha só do polling — uma falha do polling marcava
    // DOWN e a ação era recusada sem nem tentar o POST (bloco 30).
    if (sendCookie) {
      cookieStore.getCookieHeader(host)?.trim()?.takeIf { it.isNotEmpty() }
        ?.let { builder.header("Cookie", it) }
    }
    return builder
  }

  /** Executa e devolve resposta + headers Set-Cookie (só o claim usa). */
  private suspend fun execute(
    host: String,
    path: String,
    body: JSONObject?,
    sendCookie: Boolean = true,
    timeoutMs: Long = 15_000,
    connectTimeoutMs: Long = minOf(5_000L, timeoutMs),
  ): Pair<RemoteResponse, List<String>> =
    withContext(Dispatchers.IO) {
      val builder = requestBuilder(host, path, sendCookie)
      val request =
        if (body == null) {
          builder.get().build()
        } else {
          builder
            .header("X-MeetingPanel-Action", "1")
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        }
      // Timeout é o TOTAL (connect+leitura): antes connect 5 s +
      // call timeout+5 s fazia o "3 s" do DOWN virar 8 s. Ações lentas
      // pedem timeout maior (30–90 s), com connect curto separado.
      val client =
        baseClient.newBuilder()
          .connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
          .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
          .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
          .build()
      client.newCall(request).execute().use { response ->
        val text = runCatching { response.body?.string() }.getOrNull()
        RemoteResponse(response.code, parseJson(text)) to response.headers("Set-Cookie")
      }
    }

  /** Valor de `meetingpanel_session=` num par `nome=valor` (header ou
   *  Set-Cookie); null p/ outro cookie ou valor vazio. */
  private fun sessionCookieValue(part: String): String? =
    part.trim()
      .takeIf { it.startsWith("meetingpanel_session=") }
      ?.substringAfter('=')
      ?.substringBefore(';')
      ?.trim()
      ?.takeIf { it.isNotEmpty() }

  private fun parseJson(text: String?): JSONObject? {
    val trimmed = text?.trim().orEmpty()
    if (!trimmed.startsWith("{")) return null
    return runCatching { JSONObject(trimmed) }.getOrNull()
  }

  private fun errorFrom(status: Int, json: JSONObject): RemoteApiException {
    // Texto do servidor vence; sem texto, mensagem do app no idioma dele.
    val serverMessage = json.optString("error").ifEmpty { json.optString("message") }
    if (serverMessage.isNotEmpty()) {
      return RemoteApiException(status, json.optString("errorCode"), serverMessage)
    }
    val res =
      when (status) {
        401, 403 -> R.string.err_session_or_permission
        429 -> R.string.err_too_many_attempts
        else -> R.string.err_pc_http
      }
    return RemoteApiException(
      status,
      json.optString("errorCode"),
      "HTTP $status",
      messageRes = res,
      messageArg = if (res == R.string.err_pc_http) status else null,
    )
  }

  private fun Throwable.asRemoteApiException(): RemoteApiException =
    when (this) {
      is RemoteApiException -> this
      is CancellationException -> throw this
      is IllegalArgumentException ->
        RemoteApiException(
          0,
          "badHost",
          message ?: "invalid address",
          this,
          messageRes = R.string.err_invalid_address,
        )
      else ->
        when (PostQueuePolicy.classifyNetworkFailure(this)) {
          PostQueuePolicy.NetworkFailure.UNREACHABLE ->
            RemoteApiException(
              0,
              "unreachable",
              "PC unreachable",
              this,
              messageRes = R.string.err_pc_unreachable,
            )
          PostQueuePolicy.NetworkFailure.TIMEOUT ->
            RemoteApiException(
              0,
              "timeout",
              "PC timed out",
              this,
              messageRes = R.string.err_pc_timeout,
            )
          PostQueuePolicy.NetworkFailure.OTHER ->
            RemoteApiException(
              0,
              "network",
              "PC unreachable",
              this,
              messageRes = R.string.err_pc_unreachable,
            )
        }
    }

  private companion object {
    val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
  }
}
