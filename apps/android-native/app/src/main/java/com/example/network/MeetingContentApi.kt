package com.example.network

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
data class PreflightCheckItem(
  val id: String = "",
  val status: String = "unknown",
  val label: String = "",
  val detail: String = "",
)

@Serializable
data class PreflightMediaItem(
  val id: String = "",
  val title: String = "",
  val status: String = "unknown",
  val detail: String = "",
)

@Serializable
data class PreflightReport(
  val ok: Boolean = false,
  val checkedAt: String = "",
  val checks: List<PreflightCheckItem> = emptyList(),
  val items: List<PreflightMediaItem> = emptyList(),
)

@Serializable
data class CalendarInfo(
  val fetchedOn: String = "",
  val memorialDate: String = "",
  val memorialDays: Long? = null,
  val yearText: String = "",
  val dailyText: String = "",
  val dailyDate: String = "",
  val source: String = "",
)

@Serializable
private data class CalendarEnvelope(
  val ok: Boolean = false,
  val calendar: CalendarInfo? = null,
)

sealed interface PreflightFetchResult {
  data class Loaded(
    val host: String,
    val preflight: PreflightReport?,
    val calendar: CalendarInfo?,
  ) : PreflightFetchResult

  data object Unauthorized : PreflightFetchResult
  data object Unreachable : PreflightFetchResult
}

interface MeetingContentClient {
  suspend fun fetchPreflightAndCalendar(host: String, cookieHeader: String?): PreflightFetchResult

  /**
   * Reunião em andamento no PC (cronômetro rodando ou overlay no ar)?
   * null = não deu pra confirmar. Gate do self-update: null bloqueia.
   */
  suspend fun fetchMeetingActive(host: String, cookieHeader: String?): Boolean? = null
}

/**
 * Cliente somente-leitura para `GET /api/preflight` e `GET /api/calendar`
 * (rotas permitidas na allowlist de `view` e `operate` em `rust/src/auth.rs`).
 */
class MeetingContentApi : MeetingContentClient {

  private val client: OkHttpClient =
    OkHttpClient.Builder()
      .followRedirects(false)
      .followSslRedirects(false)
      .retryOnConnectionFailure(false)
      .connectTimeout(2500L, TimeUnit.MILLISECONDS)
      .readTimeout(4000L, TimeUnit.MILLISECONDS)
      .callTimeout(5000L, TimeUnit.MILLISECONDS)
      .build()

  override suspend fun fetchPreflightAndCalendar(
    host: String,
    cookieHeader: String?,
  ): PreflightFetchResult {
    if (!TargetResolver.isPrivateIpv4(host)) return PreflightFetchResult.Unreachable
    return withContext(Dispatchers.IO) {
      coroutineScope {
        val preflightCall = async { fetchPath(host, "/api/preflight", cookieHeader) }
        val calendarCall = async { fetchPath(host, "/api/calendar", cookieHeader) }

        val preflightRes = preflightCall.await()
        val calendarRes = calendarCall.await()

        if (preflightRes.code == 401 || calendarRes.code == 401) {
          return@coroutineScope PreflightFetchResult.Unauthorized
        }
        val preflight = preflightRes.body?.let(::parsePreflightJson)
        val calendar = calendarRes.body?.let(::parseCalendarJson)

        if (preflight == null && calendar == null) {
          PreflightFetchResult.Unreachable
        } else {
          PreflightFetchResult.Loaded(host = host, preflight = preflight, calendar = calendar)
        }
      }
    }
  }

  override suspend fun fetchMeetingActive(host: String, cookieHeader: String?): Boolean? {
    if (!TargetResolver.isPrivateIpv4(host)) return null
    return withContext(Dispatchers.IO) {
      val res = fetchPath(host, "/api/state", cookieHeader)
      if (res.code != 200) return@withContext null
      val body = res.body ?: return@withContext null
      com.example.system.LiveTimerParser.parseStateJson(body)?.meetingActive
    }
  }

  private data class HttpFetchOutcome(val code: Int, val body: String?)

  private fun fetchPath(host: String, path: String, cookieHeader: String?): HttpFetchOutcome {
    val url = "http://$host:${TargetResolver.SERVER_PORT}$path"
    val req =
      Request.Builder()
        .url(url)
        .get()
        .apply {
          val trimmed = cookieHeader?.trim().orEmpty()
          if (trimmed.isNotEmpty()) header("Cookie", trimmed)
        }
        .build()

    return try {
      client.newCall(req).execute().use { resp ->
        when (resp.code) {
          200 -> HttpFetchOutcome(200, resp.body?.string())
          401,
          403 -> HttpFetchOutcome(401, null)
          else -> HttpFetchOutcome(resp.code, null)
        }
      }
    } catch (_: IOException) {
      HttpFetchOutcome(-1, null)
    }
  }

  companion object {
    private val jsonParser = Json {
      ignoreUnknownKeys = true
      isLenient = true
      coerceInputValues = true
    }

    internal fun parsePreflightJson(raw: String): PreflightReport? =
      runCatching {
        val parsed = jsonParser.decodeFromString<PreflightReport>(raw)
        if (parsed.ok) parsed else null
      }.getOrNull()

    internal fun parseCalendarJson(raw: String): CalendarInfo? =
      runCatching {
        val parsed = jsonParser.decodeFromString<CalendarEnvelope>(raw)
        if (parsed.ok) parsed.calendar else null
      }.getOrNull()
  }
}
