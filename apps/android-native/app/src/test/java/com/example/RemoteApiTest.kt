package com.example

import com.example.core.RemoteRole
import com.example.network.RemoteApi
import com.example.network.RemoteApiException
import com.example.network.RemoteConnection
import com.example.network.SessionCookieStore
import com.example.network.SseParser
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.Source
import okio.Timeout
import okio.buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RemoteApiTest {

  private class FakeCookieStore(var header: String? = null) : SessionCookieStore {
    override fun getCookieHeader(host: String): String? = header
    override fun clearSessionCookies(host: String) {
      header = null
    }
  }

  private fun response(
    request: Request,
    code: Int,
    body: String,
    contentType: String = "application/json",
    headers: Map<String, String> = emptyMap(),
    extraHeaders: List<Pair<String, String>> = emptyList(),
  ): Response {
    val builder =
      Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message("HTTP $code")
        .body(body.toResponseBody(contentType.toMediaType()))
    headers.forEach { (name, value) -> builder.header(name, value) }
    extraHeaders.forEach { (name, value) -> builder.addHeader(name, value) }
    return builder.build()
  }

  private fun apiWith(
    cookieStore: FakeCookieStore = FakeCookieStore(),
    writtenCookies: MutableList<Pair<String, String>> = mutableListOf(),
    handler: (Request) -> Response,
  ): RemoteApi {
    val client =
      OkHttpClient.Builder()
        .addInterceptor(Interceptor { chain -> handler(chain.request()) })
        .build()
    return RemoteApi(
      cookieStore = cookieStore,
      client = client,
      // Writer realista: grava no store como o CookieManager faria.
      cookieWriter = { host, cookie ->
        writtenCookies += host to cookie
        cookieStore.header = cookie.substringBefore(';')
      },
    ).apply { jitter = false }
  }

  /** Corpo SSE que entrega [text] e fica aberto (como o servidor real). */
  private fun openSseBody(text: String): ResponseBody {
    val initial = Buffer().writeUtf8(text)
    var closed = false
    val source =
      object : Source {
        override fun read(sink: Buffer, byteCount: Long): Long {
          if (initial.size > 0) return initial.read(sink, byteCount)
          // Call.cancel() não fecha corpo de interceptor (sem socket);
          // EOF após 2 s destrava o cancelamento do coletor no teste.
          val deadline = System.currentTimeMillis() + 2_000
          while (!closed && System.currentTimeMillis() < deadline) Thread.sleep(25)
          return -1
        }

        override fun timeout(): Timeout = Timeout.NONE

        override fun close() {
          closed = true
        }
      }
    return object : ResponseBody() {
      override fun contentType() = "text/event-stream".toMediaType()
      override fun contentLength(): Long = -1
      override fun source(): BufferedSource = source.buffer()
    }
  }

  private fun requestBody(request: Request): String {
    val buffer = Buffer()
    request.body?.writeTo(buffer)
    return buffer.readUtf8()
  }

  @Test
  fun claimPairSendsTokenAndWritesSessionCookie() = runBlocking {
    val written = mutableListOf<Pair<String, String>>()
    var sentBody = ""
    var sentCookie: String? = "unset"
    val api =
      apiWith(FakeCookieStore("meetingpanel_session=old"), written) { request ->
        assertEquals("/api/pair/claim", request.url.encodedPath)
        sentBody = requestBody(request)
        sentCookie = request.header("Cookie")
        response(
          request,
          200,
          """{"ok":true,"deviceId":"dev1","sessionToken":"tok",
              "role":"operate","sessionExpiresAt":1893456000}""",
          headers =
            mapOf(
              "Set-Cookie" to
                "meetingpanel_session=tok; Path=/; HttpOnly; SameSite=Lax; Max-Age=43200",
            ),
        )
      }

    val session = api.claimPair("192.168.0.10", " qr-token ", "Pixel").getOrThrow()

    assertEquals(RemoteRole.OPERATE, session.role)
    assertTrue(session.canOperate)
    assertEquals("dev1", session.deviceId)
    assertEquals(1893456000L, session.expiresAtEpochSec)
    val sent = JSONObject(sentBody)
    assertEquals("qr-token", sent.getString("token"))
    assertEquals("Pixel", sent.getString("deviceName"))
    assertNull(sentCookie) // claim não manda cookie antigo
    assertEquals(1, written.size)
    assertEquals("192.168.0.10", written[0].first)
    assertTrue(written[0].second.startsWith("meetingpanel_session=tok;"))
  }

  @Test
  fun claimPairFailureCarriesServerErrorAndWritesNothing() = runBlocking {
    val written = mutableListOf<Pair<String, String>>()
    val api =
      apiWith(writtenCookies = written) { request ->
        response(
          request,
          401,
          """{"ok":false,"errorCode":"pairingInvalid","error":"Código inválido."}""",
        )
      }

    val result = api.claimPair("192.168.0.10", "bad")

    val error = result.exceptionOrNull() as RemoteApiException
    assertEquals(401, error.status)
    assertEquals("pairingInvalid", error.errorCode)
    assertEquals("Código inválido.", error.message)
    assertTrue(error.isUnauthorized)
    assertTrue(written.isEmpty())
  }

  /**
   * Regressão: aparelho já pareado só-ver re-pareia como operador, mas a
   * gravação do cookie novo se perde e o cookie velho (view) continua no
   * store. O claim NÃO pode declarar sucesso: a sessão devolvida
   * (operate) montava UI de operador com credencial view — revalidação
   * virava view e operar caía no toast "Somente leitura neste aparelho.".
   */
  @Test
  fun claimPairWithStaleViewCookieAndLostWriteFails() = runBlocking {
    val store = FakeCookieStore("meetingpanel_session=old-view-token")
    // cookieWriter que não grava nada: escrita perdida no CookieManager.
    val client =
      OkHttpClient.Builder()
        .addInterceptor(
          Interceptor { chain ->
            response(
              chain.request(),
              200,
              """{"ok":true,"deviceId":"dev2","sessionToken":"new-operate-token",
                  "role":"operate","sessionExpiresAt":1893456000}""",
              headers =
                mapOf(
                  "Set-Cookie" to
                    "meetingpanel_session=new-operate-token; Path=/; HttpOnly; SameSite=Lax; Max-Age=43200",
                ),
            )
          }
        )
        .build()
    val api = RemoteApi(cookieStore = store, client = client, cookieWriter = { _, _ -> })

    val result = api.claimPair("192.168.0.10", "qr-token", "Pixel")

    val error = result.exceptionOrNull() as RemoteApiException
    assertEquals("cookie", error.errorCode)
  }

  /** Idem, mas a regravaçao após limpar o cookie velho pousa: sucesso
   *  só com o token novo (único) no store. */
  @Test
  fun claimPairClearsStaleCookieAndRewritesNewToken() = runBlocking {
    val store = FakeCookieStore("meetingpanel_session=old-view-token")
    var writes = 0
    val client =
      OkHttpClient.Builder()
        .addInterceptor(
          Interceptor { chain ->
            response(
              chain.request(),
              200,
              """{"ok":true,"deviceId":"dev2","sessionToken":"new-operate-token",
                  "role":"operate","sessionExpiresAt":1893456000}""",
              headers =
                mapOf(
                  "Set-Cookie" to
                    "meetingpanel_session=new-operate-token; Path=/; HttpOnly; SameSite=Lax; Max-Age=43200",
                ),
            )
          }
        )
        .build()
    val api =
      RemoteApi(
        cookieStore = store,
        client = client,
        cookieWriter = { _, cookie ->
          writes++
          // 1ª escrita perdida (cookie velho segue); a regravaçao pousa.
          if (writes > 1) store.header = cookie.substringBefore(';')
        },
      )

    val session = api.claimPair("192.168.0.10", "qr-token", "Pixel").getOrThrow()

    assertTrue(session.canOperate)
    assertEquals("meetingpanel_session=new-operate-token", store.header)
  }

  /** Corpo x Set-Cookie divergindo: falha sem tocar na sessão atual. */
  @Test
  fun claimPairTokenMismatchPreservesStoredCookie() = runBlocking {
    val store = FakeCookieStore("meetingpanel_session=old-view-token")
    val written = mutableListOf<Pair<String, String>>()
    val api =
      apiWith(store, written) { request ->
        response(
          request,
          200,
          """{"ok":true,"deviceId":"dev2","sessionToken":"body-token",
              "role":"operate","sessionExpiresAt":1893456000}""",
          headers =
            mapOf(
              "Set-Cookie" to
                "meetingpanel_session=cookie-token; Path=/; HttpOnly; SameSite=Lax",
            ),
        )
      }

    val result = api.claimPair("192.168.0.10", "qr-token", "Pixel")

    val error = result.exceptionOrNull() as RemoteApiException
    assertEquals("cookie", error.errorCode)
    assertEquals("meetingpanel_session=old-view-token", store.header)
    assertTrue(written.isEmpty())
  }

  /** Token com `;` não pode virar atributo de cookie ao interpolar. */
  @Test
  fun claimPairRejectsTokenWithCookieAttributeInjection() = runBlocking {
    val store = FakeCookieStore("meetingpanel_session=old-view-token")
    val written = mutableListOf<Pair<String, String>>()
    val api =
      apiWith(store, written) { request ->
        response(
          request,
          200,
          """{"ok":true,"deviceId":"dev2",
              "sessionToken":"x; Domain=evil.example",
              "role":"operate","sessionExpiresAt":1893456000}""",
        )
      }

    val result = api.claimPair("192.168.0.10", "qr-token", "Pixel")

    val error = result.exceptionOrNull() as RemoteApiException
    assertEquals("cookie", error.errorCode)
    assertEquals("meetingpanel_session=old-view-token", store.header)
    assertTrue(written.isEmpty())
  }

  @Test
  fun fetchStateAndSessionSendStoredCookie() = runBlocking {
    val seenCookies = CopyOnWriteArrayList<String?>()
    val api =
      apiWith(FakeCookieStore("meetingpanel_session=abc")) { request ->
        seenCookies += request.header("Cookie")
        when (request.url.encodedPath) {
          "/api/state" -> response(request, 200, """{"revision":3}""")
          "/api/session" ->
            response(
              request,
              200,
              """{"ok":true,"local":false,"role":"view","name":"Celular",
                  "sessionExpiresAt":1893456000}""",
            )
          else -> response(request, 404, """{"error":"rota"}""")
        }
      }

    assertEquals(3L, api.fetchState("10.0.0.5").getLong("revision"))
    val session = api.fetchSession("10.0.0.5").getOrThrow()
    assertEquals(RemoteRole.VIEW, session.role)
    assertFalse(session.canOperate)
    assertEquals(listOf("meetingpanel_session=abc", "meetingpanel_session=abc"), seenCookies)
  }

  @Test
  fun fetchSessionStoresRenewedCookieFromServer() = runBlocking {
    // Bloco 36: renovação deslizante — a expiração nova precisa
    // pousar no store, senão o cookie do pareamento expira no
    // aparelho com a sessão viva no PC. Mas o Set-Cookie nunca é
    // verbatim: cookie remontado local, Max-Age do sessionExpiresAt
    // com teto de 30 d (aqui o corpo pede anos: vale o teto, não os
    // 43200 do header nem Domain/Path alargados).
    val store = FakeCookieStore("meetingpanel_session=abc")
    val written = mutableListOf<Pair<String, String>>()
    val api =
      apiWith(store, written) { request ->
        response(
          request,
          200,
          """{"ok":true,"local":false,"role":"operate","name":"Celular",
              "sessionExpiresAt":1893456000}""",
          headers =
            mapOf(
              "Set-Cookie" to
                "meetingpanel_session=abc; Path=/api; Domain=evil; Max-Age=43200",
            ),
        )
      }

    val session = api.fetchSession("10.0.0.5").getOrThrow()

    assertTrue(session.canOperate)
    assertEquals(
      listOf(
        "10.0.0.5" to
          "meetingpanel_session=abc; Path=/; HttpOnly; SameSite=Lax; Max-Age=2592000",
      ),
      written,
    )
    assertEquals("meetingpanel_session=abc", store.header)
  }

  @Test
  fun fetchSessionIgnoresDivergentZeroAndDuplicateCookies() = runBlocking {
    // Crítico eng. bloco 36: PC falso/comprometido não troca nem
    // apaga a credencial via /api/session.
    val cases =
      listOf(
        // Token divergente do guardado.
        listOf("meetingpanel_session=evil; Path=/; Max-Age=43200"),
        // Max-Age=0 apagaria o pareamento.
        listOf("meetingpanel_session=abc; Path=/; Max-Age=0"),
        // Duplicado (mesmo token duas vezes).
        listOf(
          "meetingpanel_session=abc; Path=/; Max-Age=43200",
          "meetingpanel_session=abc; Path=/; Max-Age=43200",
        ),
      )
    for (setCookies in cases) {
      val store = FakeCookieStore("meetingpanel_session=abc")
      val written = mutableListOf<Pair<String, String>>()
      val api =
        apiWith(store, written) { request ->
          response(
            request,
            200,
            """{"ok":true,"local":false,"role":"operate","sessionExpiresAt":1893456000}""",
            extraHeaders = setCookies.map { "Set-Cookie" to it },
          )
        }
      api.fetchSession("10.0.0.5").getOrThrow()
      assertEquals(setCookies.toString(), emptyList<Pair<String, String>>(), written)
      assertEquals("meetingpanel_session=abc", store.header)
    }
    // Guardado duplicado no store: também não mexe.
    val store = FakeCookieStore("meetingpanel_session=abc; meetingpanel_session=abc")
    val written = mutableListOf<Pair<String, String>>()
    val api =
      apiWith(store, written) { request ->
        response(
          request,
          200,
          """{"ok":true,"local":false,"role":"operate","sessionExpiresAt":1893456000}""",
          headers = mapOf("Set-Cookie" to "meetingpanel_session=abc; Max-Age=43200"),
        )
      }
    api.fetchSession("10.0.0.5").getOrThrow()
    assertTrue(written.isEmpty())
  }

  @Test
  fun fetchSessionFlushesCookieOnlyWhenExpiryIncreases() = runBlocking {
    // fetchSession roda a cada 60 s: flush só quando a expiração
    // aumenta; mesma expiração repetida não regrava.
    val store = FakeCookieStore("meetingpanel_session=abc")
    val written = mutableListOf<Pair<String, String>>()
    var expiresAt = System.currentTimeMillis() / 1000 + 3600
    val api =
      apiWith(store, written) { request ->
        response(
          request,
          200,
          """{"ok":true,"local":false,"role":"operate","sessionExpiresAt":$expiresAt}""",
          headers = mapOf("Set-Cookie" to "meetingpanel_session=abc; Max-Age=3600"),
        )
      }
    api.fetchSession("10.0.0.5").getOrThrow()
    api.fetchSession("10.0.0.5").getOrThrow()
    assertEquals(1, written.size)
    expiresAt += 3600
    api.fetchSession("10.0.0.5").getOrThrow()
    assertEquals(2, written.size)
    assertTrue(written[1].second.contains("Max-Age="))
  }

  @Test
  fun fetchStateUnauthorizedThrowsTypedError() = runBlocking {
    val api = apiWith { request -> response(request, 401, """{"errorCode":"unauthorized"}""") }
    try {
      api.fetchState("10.0.0.5")
      fail("devia lançar")
    } catch (e: RemoteApiException) {
      assertEquals(401, e.status)
      assertTrue(e.isUnauthorized)
      assertEquals(com.example.R.string.err_session_or_permission, e.messageRes)
    }
  }

  @Test
  fun postReturnsStatusAndBodyOrServerError() = runBlocking {
    val api =
      apiWith(FakeCookieStore("meetingpanel_session=abc")) { request ->
        val body = JSONObject(requestBody(request))
        if (body.optString("action") == "hide") {
          response(request, 200, """{"ok":true,"revision":9}""")
        } else {
          response(
            request,
            403,
            """{"ok":false,"errorCode":"readonly","error":"Só ver não opera."}""",
          )
        }
      }

    val ok = api.post("10.0.0.5", "/api/action", JSONObject().put("action", "hide"))
    assertEquals(200, ok.getOrThrow().status)
    assertEquals(9L, ok.getOrThrow().body!!.getLong("revision"))

    val denied = api.post("10.0.0.5", "/api/timer", JSONObject().put("action", "start"))
    val error = denied.exceptionOrNull() as RemoteApiException
    assertEquals(403, error.status)
    assertEquals("readonly", error.errorCode)
    assertEquals("Só ver não opera.", error.message)
  }

  @Test
  fun invalidHostFailsClosedWithoutNetwork() = runBlocking {
    val api = apiWith { throw AssertionError("não devia chamar a rede") }
    val result = api.post("8.8.8.8", "/api/action", JSONObject())
    val error = result.exceptionOrNull() as RemoteApiException
    assertEquals(0, error.status)
    assertEquals("badHost", error.errorCode)
  }

  @Test
  fun sseParserHandlesEventsCommentsAndMultilineData() {
    val parser = SseParser()
    assertNull(parser.feed(": heartbeat"))
    assertNull(parser.feed("event: state"))
    assertNull(parser.feed("data: {\"revision\":1,"))
    assertNull(parser.feed("data: \"overlay\":{}}"))
    val state = parser.feed("")
    assertEquals("state", state?.name)
    assertEquals("{\"revision\":1,\n\"overlay\":{}}", state?.data)

    assertNull(parser.feed("data: {\"serverTime\":1}\r"))
    assertEquals("message", parser.feed("")?.name)

    assertNull(parser.feed("id: 7"))
    assertNull(parser.feed("retry: 1000"))
    assertNull(parser.feed("event:ping"))
    assertNull(parser.feed("data:{\"serverTime\":2}"))
    val ping = parser.feed("")
    assertEquals("ping", ping?.name)
    assertEquals("{\"serverTime\":2}", ping?.data)

    assertNull(parser.feed("")) // branco sem evento não despacha
  }

  @Test
  fun eventsEmitsStateAndVideoFromSse() = runBlocking {
    val sseBody =
      "event: state\ndata: {\"revision\":1,\"overlay\":{\"mode\":\"cover\"}}\n\n" +
        "event: ping\ndata: {\"serverTime\":1}\n\n" +
        "event: video\ndata: {\"revision\":1,\"video\":{\"playing\":true}}\n\n"
    val api =
      apiWith(FakeCookieStore("meetingpanel_session=abc")) { request ->
        assertEquals("/api/events", request.url.encodedPath)
        assertEquals("text/event-stream", request.header("Accept"))
        Response.Builder()
          .request(request)
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(openSseBody(sseBody))
          .build()
      }
    api.initialBackoffMs = 10
    api.pollIntervalMs = 10

    val events = CopyOnWriteArrayList<JSONObject>()
    val job = launch { api.events("10.0.0.5").collect { events += it } }
    withTimeout(10_000) { while (events.size < 2) delay(10) }
    assertEquals(RemoteConnection.LIVE, api.connection.value)
    job.cancel()

    assertEquals(1L, events[0].getLong("revision"))
    assertEquals("video", events[1].getString("_event"))
    assertTrue(events[1].getJSONObject("video").getBoolean("playing"))
  }

  // Bloco 30: o SSE ia sem Cookie -> 401 sempre no servidor real,
  // nunca LIVE; estado só pelo polling e ação recusada em DOWN.
  @Test
  fun eventsSendsSessionCookieOnSseRequest() = runBlocking {
    var sseCookie: String? = "unset"
    val api =
      apiWith(FakeCookieStore("meetingpanel_session=abc")) { request ->
        when (request.url.encodedPath) {
          "/api/events" -> {
            sseCookie = request.header("Cookie")
            if (sseCookie == null) {
              response(request, 401, """{"errorCode":"unauthorized"}""")
            } else {
              Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(openSseBody("event: state\ndata: {\"revision\":1}\n\n"))
                .build()
            }
          }
          else -> response(request, 200, """{"revision":1}""")
        }
      }
    api.initialBackoffMs = 10
    api.pollIntervalMs = 10

    val events = CopyOnWriteArrayList<JSONObject>()
    val job = launch { api.events("10.0.0.5").collect { events += it } }
    withTimeout(10_000) { while (events.isEmpty()) delay(10) }
    assertEquals(1L, events[0].getLong("revision"))
    assertEquals("meetingpanel_session=abc", sseCookie)
    assertEquals(RemoteConnection.LIVE, api.connection.value)
    job.cancel()
  }

  @Test
  fun eventsFallsBackToPollingWhenSseFails() = runBlocking {
    val revision = AtomicInteger(1)
    val api =
      apiWith(FakeCookieStore("meetingpanel_session=abc")) { request ->
        when (request.url.encodedPath) {
          "/api/events" -> response(request, 500, """{"error":"sem sse"}""")
          "/api/state" ->
            response(request, 200, """{"revision":${revision.getAndIncrement()}}""")
          else -> response(request, 404, "{}")
        }
      }
    api.initialBackoffMs = 20
    api.maxBackoffMs = 20
    api.pollIntervalMs = 20

    val events = CopyOnWriteArrayList<JSONObject>()
    val job = launch { api.events("10.0.0.5").collect { events += it } }
    withTimeout(10_000) { while (events.size < 2) delay(10) }
    assertEquals(RemoteConnection.POLLING, api.connection.value)
    job.cancel()

    // Polling emite cada revision uma vez (dedupe), em ordem.
    assertEquals(listOf(1L, 2L), events.take(2).map { it.getLong("revision") })
  }

  @Test
  fun eventsFirstEmissionAfterReconnectIsAuthoritative() = runBlocking {
    val connects = AtomicInteger(0)
    val api =
      apiWith(FakeCookieStore("meetingpanel_session=abc")) { request ->
        when (request.url.encodedPath) {
          "/api/events" -> {
            connects.incrementAndGet()
            response(
              request,
              200,
              "event: state\ndata: {\"revision\":5}\n\n",
              contentType = "text/event-stream",
            )
          }
          else -> response(request, 200, """{"revision":5}""")
        }
      }
    api.initialBackoffMs = 10
    api.pollIntervalMs = 10

    // Mesmo revision: SSE reemite ao reconectar (snapshot autoritativo),
    // polling não duplica.
    val first = withTimeout(10_000) { api.events("10.0.0.5").first() }
    assertEquals(5L, first.getLong("revision"))
    assertTrue(connects.get() >= 1)
  }

  // Bloco 31: DOWN velho com PC respondendo recusava ação sem tentar.
  // Só state (ressync/polling) levanta o flag p/ POLLING; POST com
  // sucesso não mascara SSE morto com state congelado.
  @Test
  fun successfulCallsLiftStaleDownToPolling() = runBlocking {
    val api =
      apiWith(FakeCookieStore("meetingpanel_session=abc")) { request ->
        when (request.url.encodedPath) {
          "/api/state" -> response(request, 200, """{"revision":7}""")
          "/api/action" -> response(request, 200, """{"ok":true,"revision":8}""")
          else -> response(request, 500, """{"error":"x"}""")
        }
      }
    assertEquals(RemoteConnection.DOWN, api.connection.value)
    // Falha não prova vida.
    assertTrue(api.post("10.0.0.5", "/api/timer", JSONObject()).isFailure)
    assertEquals(RemoteConnection.DOWN, api.connection.value)
    // Ressync de 30 s (fetchState) levanta o flag.
    api.fetchState("10.0.0.5")
    assertEquals(RemoteConnection.POLLING, api.connection.value)
  }

  @Test
  fun successfulPostDoesNotMaskDeadSse() = runBlocking {
    val api =
      apiWith(FakeCookieStore("meetingpanel_session=abc")) { request ->
        response(request, 200, """{"ok":true,"revision":8}""")
      }
    assertEquals(RemoteConnection.DOWN, api.connection.value)
    val result =
      api.post(
        "10.0.0.5",
        "/api/action",
        JSONObject().put("action", "yearText"),
      )
    assertTrue(result.isSuccess)
    // Ação foi enviada (não recusada pelo flag), mas o selo continua
    // DOWN até state de verdade chegar (SSE/polling/ressync).
    assertEquals(RemoteConnection.DOWN, api.connection.value)
  }

  @Test
  fun connectFailureIsUnreachableReadTimeoutIsNot() = runBlocking {
    val refused =
      apiWith(FakeCookieStore("meetingpanel_session=abc")) {
        throw java.net.ConnectException("refused")
      }
    val e1 = refused.post("10.0.0.5", "/api/action", JSONObject()).exceptionOrNull()
    assertTrue(e1 is RemoteApiException && e1.isUnreachable)

    val slow =
      apiWith(FakeCookieStore("meetingpanel_session=abc")) {
        throw java.net.SocketTimeoutException("timeout")
      }
    val e2 = slow.post("10.0.0.5", "/api/action", JSONObject()).exceptionOrNull()
    assertTrue(e2 is RemoteApiException && !e2.isUnreachable)
    assertEquals("timeout", (e2 as RemoteApiException).errorCode)
  }
}
