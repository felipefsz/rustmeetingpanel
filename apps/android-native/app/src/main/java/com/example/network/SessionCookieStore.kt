package com.example.network

import android.webkit.CookieManager

interface SessionCookieStore {
  fun getCookieHeader(host: String): String?
  fun clearSessionCookies(host: String)
}

/**
 * Lê ou remove cookies de sessão apenas para a origem LAN específica (`http://<host>:9387`),
 * mantendo os demais PCs salvos pareados e sem nunca persistir tokens fora da WebView.
 */
class AndroidSessionCookieStore : SessionCookieStore {
  override fun getCookieHeader(host: String): String? {
    if (!TargetResolver.isPrivateIpv4(host)) return null
    val origin = "http://$host:${TargetResolver.SERVER_PORT}"
    return runCatching { CookieManager.getInstance().getCookie(origin) }.getOrNull()
  }

  override fun clearSessionCookies(host: String) {
    if (!TargetResolver.isPrivateIpv4(host)) return
    val origin = "http://$host:${TargetResolver.SERVER_PORT}"
    runCatching {
      val cm = CookieManager.getInstance()
      val existing = cm.getCookie(origin).orEmpty()
      existing
        .split(';')
        .mapNotNull { part -> part.substringBefore('=').trim().takeIf { it.isNotEmpty() } }
        .forEach { cookieName ->
          cm.setCookie(origin, "$cookieName=; Max-Age=0; Path=/")
        }
      cm.flush()
    }
  }
}
