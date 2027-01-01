package com.example.network

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class ResolvedTarget(
  val host: String,
  val path: String,
  val isPairing: Boolean,
) {
  val fullUrl: String
    get() = "http://$host:${TargetResolver.SERVER_PORT}$path"
}

/**
 * Validação estrita de endereços e navegação na rede local.
 *
 * Espelha as regras de `apps/android/dist/index.html` e `rust/src/auth.rs`:
 * aceita somente IPv4 literal privado/loopback/link-local na porta 9387.
 * Domínios, IPs públicos, outras portas, HTTPS, credenciais na URL e
 * rotas administrativas/API são bloqueados para navegação em WebView.
 *
 * Nota: [RemoteApi] não usa [isWebViewNavigationAllowed]; rotas de operação
 * da LAN (como `/api/settings` e `/api/program`) continuam liberadas via
 * API HTTP para clientes autenticados com papel `operate` (com allowlist no
 * servidor Rust), mas permanecem bloqueadas para navegação direta em WebView.
 */
object TargetResolver {
  const val SERVER_PORT = 9387

  private val STRICT_LOCALHOST_ONLY_PREFIXES =
    listOf(
      "/api/pair/token",
      "/api/pair/devices",
      "/api/update/",
      "/api/import-playlist",
      "/api/shutdown",
      "/api/app/status",
      "/api/video/upload",
      "/api/catalog/refresh",
      "/api/obs/password",
      "/app.html",
      "/overlay.html",
    )

  private val LAN_OPERATE_API_BLOCKED_IN_WEBVIEW =
    listOf(
      "/api/settings",
      "/api/media",
      "/api/refresh",
      "/api/program",
      "/api/meeting-type",
      "/api/weekend-opening-song",
    )

  private val WEBVIEW_BLOCKED_PREFIXES =
    STRICT_LOCALHOST_ONLY_PREFIXES + LAN_OPERATE_API_BLOCKED_IN_WEBVIEW

  fun isPrivateIpv4(host: String): Boolean {
    val trimmed = host.trim()
    val parts = trimmed.split('.')
    if (parts.size != 4) return false
    val octets = IntArray(4)
    for (i in 0 until 4) {
      val part = parts[i]
      if (part.isEmpty() || part.length > 3 || !part.all { it in '0'..'9' }) return false
      val value = part.toIntOrNull() ?: return false
      if (value !in 0..255) return false
      octets[i] = value
    }
    val a = octets[0]
    val b = octets[1]
    return a == 10 ||
      a == 127 ||
      (a == 172 && b in 16..31) ||
      (a == 192 && b == 168) ||
      (a == 169 && b == 254)
  }

  fun parseTarget(raw: String?): ResolvedTarget? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    if (isPrivateIpv4(text)) {
      return ResolvedTarget(host = text, path = "/remote", isPairing = false)
    }

    val uri = runCatching { URI(text) }.getOrNull() ?: return null
    if (!uri.rawUserInfo.isNullOrEmpty()) return null

    return when (uri.scheme?.lowercase()) {
      "meetingpanel" -> parseDeepLink(uri)
      "http" -> parseHttpLink(uri)
      else -> null
    }
  }

  private fun parseDeepLink(uri: URI): ResolvedTarget? {
    val params = parseQueryParams(uri.rawQuery)
    val host = params["host"]?.trim().orEmpty()
    if (!isPrivateIpv4(host)) return null

    val action =
      (uri.host?.takeIf { it.isNotBlank() }
          ?: uri.path?.trim('/')?.takeIf { it.isNotBlank() }
          ?: "")
        .lowercase()

    return when (action) {
      "pair" -> {
        val token = params["token"]?.trim().orEmpty()
        if (token.isEmpty()) null
        else ResolvedTarget(host = host, path = "/pair?token=${encode(token)}", isPairing = true)
      }
      "remote", "" -> ResolvedTarget(host = host, path = "/remote", isPairing = false)
      else -> null
    }
  }

  private fun parseHttpLink(uri: URI): ResolvedTarget? {
    val host = uri.host?.trim().orEmpty()
    if (!isPrivateIpv4(host) || uri.port != SERVER_PORT) return null

    val path = uri.path.orEmpty()
    val params = parseQueryParams(uri.rawQuery)
    return when (path) {
      "/pair", "/pair.html" -> {
        val token = params["token"]?.trim().orEmpty()
        if (token.isEmpty()) null
        else ResolvedTarget(host = host, path = "/pair?token=${encode(token)}", isPairing = true)
      }
      "/remote", "/remote.html", "/", "" ->
        ResolvedTarget(host = host, path = "/remote", isPairing = false)
      else -> null
    }
  }

  /**
   * Valida toda navegação ou redirect dentro da WebView.
   * Quando [expectedHost] é informado, impede até redirecionamento para
   * outro IP privado diferente do PC conectado na sessão atual.
   */
  fun isWebViewNavigationAllowed(rawUrl: String?, expectedHost: String? = null): Boolean {
    val url = rawUrl?.trim().orEmpty()
    if (url.isEmpty()) return false
    if (url == "about:blank") return true

    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    if (uri.scheme?.lowercase() != "http") return false
    if (!uri.rawUserInfo.isNullOrEmpty()) return false
    if (uri.port != SERVER_PORT) return false

    val host = uri.host?.trim().orEmpty()
    if (!isPrivateIpv4(host)) return false
    if (expectedHost != null && host != expectedHost) return false

    val path = uri.path.orEmpty()
    if (WEBVIEW_BLOCKED_PREFIXES.any { path == it || path.startsWith(it) }) {
      return false
    }
    return true
  }

  private fun parseQueryParams(rawQuery: String?): Map<String, String> {
    if (rawQuery.isNullOrBlank()) return emptyMap()
    val result = linkedMapOf<String, String>()
    for (pair in rawQuery.split('&')) {
      if (pair.isEmpty()) continue
      val idx = pair.indexOf('=')
      val rawKey = if (idx >= 0) pair.substring(0, idx) else pair
      val rawVal = if (idx >= 0) pair.substring(idx + 1) else ""
      val key = decode(rawKey)
      if (key.isNotEmpty() && !result.containsKey(key)) {
        result[key] = decode(rawVal)
      }
    }
    return result
  }

  private fun encode(value: String): String =
    URLEncoder.encode(value, StandardCharsets.UTF_8.name())

  private fun decode(value: String): String =
    runCatching { URLDecoder.decode(value, StandardCharsets.UTF_8.name()) }.getOrDefault(value)
}
