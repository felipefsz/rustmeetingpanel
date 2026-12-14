package com.example.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import java.io.IOException
import java.net.Inet4Address
import java.util.Collections
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

sealed interface SessionCheckResult {
  data class Valid(val meetingLabel: String) : SessionCheckResult
  data object Unauthorized : SessionCheckResult
  data object Unreachable : SessionCheckResult
}

interface LanProber {
  val hasWifiFlow: Flow<Boolean>
  suspend fun isServerReachable(host: String, timeoutMs: Long = 2500L): Boolean
  fun hasActiveNetwork(): Boolean
  suspend fun checkSessionAndMeeting(host: String, cookieHeader: String?): SessionCheckResult
  suspend fun discoverLanPcs(onFound: (String) -> Unit): List<String>
}

/**
 * Sonda leve do servidor do PC na LAN:
 * - Reachability via `/icons/icon-192.png` (endpoint público em `auth.rs`).
 * - Validação opcional de sessão e semana ativa via `GET /api/state` usando
 *   o cookie em memória sem gravar tokens.
 * - Varredura sob demanda da sub-rede privada `/24` apenas quando solicitada pelo usuário.
 */
class ServerProbe(private val context: Context) : LanProber {

  private val baseClient: OkHttpClient =
    OkHttpClient.Builder()
      .followRedirects(false)
      .followSslRedirects(false)
      .retryOnConnectionFailure(false)
      .build()

  override val hasWifiFlow: Flow<Boolean> =
    callbackFlow {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) {
          trySend(false)
          close()
          return@callbackFlow
        }

        fun emitCurrent() {
          trySend(hasActiveNetwork())
        }

        val callback =
          object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
              emitCurrent()
            }

            override fun onLost(network: Network) {
              emitCurrent()
            }

            override fun onCapabilitiesChanged(
              network: Network,
              networkCapabilities: NetworkCapabilities,
            ) {
              emitCurrent()
            }
          }

        emitCurrent()
        val request =
          NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            .build()
        runCatching { cm.registerNetworkCallback(request, callback) }
        awaitClose { runCatching { cm.unregisterNetworkCallback(callback) } }
      }
      .distinctUntilChanged()

  override suspend fun isServerReachable(host: String, timeoutMs: Long): Boolean {
    if (!TargetResolver.isPrivateIpv4(host)) return false
    return withContext(Dispatchers.IO) {
      val client =
        baseClient
          .newBuilder()
          .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
          .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
          .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
          .build()

      val url =
        "http://$host:${TargetResolver.SERVER_PORT}/icons/icon-192.png?t=${System.currentTimeMillis()}"
      val request = Request.Builder().url(url).get().build()
      try {
        client.newCall(request).execute().use { response -> response.isSuccessful }
      } catch (_: IOException) {
        false
      }
    }
  }

  override fun hasActiveNetwork(): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
      caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
      caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
  }

  override suspend fun checkSessionAndMeeting(
    host: String,
    cookieHeader: String?,
  ): SessionCheckResult {
    if (!TargetResolver.isPrivateIpv4(host)) return SessionCheckResult.Unreachable
    return withContext(Dispatchers.IO) {
      val client =
        baseClient
          .newBuilder()
          .connectTimeout(2200L, TimeUnit.MILLISECONDS)
          .readTimeout(2200L, TimeUnit.MILLISECONDS)
          .callTimeout(2500L, TimeUnit.MILLISECONDS)
          .build()

      val url = "http://$host:${TargetResolver.SERVER_PORT}/api/state"
      val reqBuilder = Request.Builder().url(url).get()
      val trimmedCookie = cookieHeader?.trim().orEmpty()
      if (trimmedCookie.isNotEmpty()) {
        reqBuilder.header("Cookie", trimmedCookie)
      }

      try {
        client.newCall(reqBuilder.build()).execute().use { response ->
          when (response.code) {
            200 -> {
              val body = response.body?.string().orEmpty()
              SessionCheckResult.Valid(meetingLabel = extractMeetingLabel(body))
            }
            401,
            403 -> SessionCheckResult.Unauthorized
            else -> SessionCheckResult.Unreachable
          }
        }
      } catch (_: IOException) {
        SessionCheckResult.Unreachable
      }
    }
  }

  override suspend fun discoverLanPcs(onFound: (String) -> Unit): List<String> {
    val (prefix, selfIp) = getLocalLanPrefixAndSelf() ?: return emptyList()
    val candidates =
      (1..254)
        .map { "$prefix.$it" }
        .filter { it != selfIp && TargetResolver.isPrivateIpv4(it) }
    val found = Collections.synchronizedList(mutableListOf<String>())
    val semaphore = Semaphore(24)

    return coroutineScope {
      candidates
        .map { ip ->
          async(Dispatchers.IO) {
            semaphore.withPermit {
              if (isServerReachable(ip, timeoutMs = 600L)) {
                found += ip
                withContext(Dispatchers.Main.immediate) { onFound(ip) }
              }
            }
          }
        }
        .awaitAll()
      found.distinct().sortedBy { it.substringAfterLast('.').toIntOrNull() ?: 0 }
    }
  }

  private fun getLocalLanPrefixAndSelf(): Pair<String, String>? {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
    val network = cm.activeNetwork ?: return null
    val caps = cm.getNetworkCapabilities(network) ?: return null
    val isLan =
      caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    if (!isLan) return null
    val linkProps = cm.getLinkProperties(network) ?: return null
    for (linkAddr in linkProps.linkAddresses) {
      val addr = linkAddr.address
      if (addr is Inet4Address && !addr.isLoopbackAddress) {
        val host = addr.hostAddress ?: continue
        if (TargetResolver.isPrivateIpv4(host)) {
          return host.substringBeforeLast('.') to host
        }
      }
    }
    return null
  }

  companion object {
    internal fun extractMeetingLabel(jsonBody: String): String =
      runCatching {
        val root = JSONObject(jsonBody)
        val meeting = root.optJSONObject("meeting") ?: return@runCatching ""
        val dateRange = meeting.optString("dateRange", "").trim()
        val pub = meeting.optJSONObject("publication")
        val pubLabel =
          pub?.optString("label", "")?.trim().orEmpty().ifEmpty {
            pub?.optString("title", "")?.trim().orEmpty()
          }
        listOf(dateRange, pubLabel).filter { it.isNotEmpty() }.joinToString(" · ")
      }.getOrDefault("")
  }
}
