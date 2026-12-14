package com.example

import com.example.data.DeviceStorage
import com.example.data.SavedPc
import com.example.network.TargetResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TargetResolverTest {

  @Test
  fun privateIpv4ValidationMatchesServerGuard() {
    assertTrue(TargetResolver.isPrivateIpv4("192.168.0.10"))
    assertTrue(TargetResolver.isPrivateIpv4("10.0.2.2"))
    assertTrue(TargetResolver.isPrivateIpv4("172.16.0.5"))
    assertTrue(TargetResolver.isPrivateIpv4("172.31.255.254"))
    assertTrue(TargetResolver.isPrivateIpv4("127.0.0.1"))
    assertTrue(TargetResolver.isPrivateIpv4("169.254.1.2"))

    assertFalse(TargetResolver.isPrivateIpv4("8.8.8.8"))
    assertFalse(TargetResolver.isPrivateIpv4("172.32.0.1"))
    assertFalse(TargetResolver.isPrivateIpv4("172.15.0.1"))
    assertFalse(TargetResolver.isPrivateIpv4("192.169.0.1"))
    assertFalse(TargetResolver.isPrivateIpv4("localhost"))
    assertFalse(TargetResolver.isPrivateIpv4("example.com"))
    assertFalse(TargetResolver.isPrivateIpv4("192.168.0.256"))
    assertFalse(TargetResolver.isPrivateIpv4("192.168.0"))
  }

  @Test
  fun parseTargetAcceptsPrivateIpQrLinksAndDeepLinks() {
    val ip = TargetResolver.parseTarget("192.168.1.42")
    assertNotNull(ip)
    assertEquals("http://192.168.1.42:9387/remote", ip!!.fullUrl)
    assertFalse(ip.isPairing)

    val httpPair = TargetResolver.parseTarget("http://192.168.0.10:9387/pair?token=abc123")
    assertNotNull(httpPair)
    assertEquals("http://192.168.0.10:9387/pair?token=abc123", httpPair!!.fullUrl)
    assertTrue(httpPair.isPairing)

    val deepPair = TargetResolver.parseTarget("meetingpanel://pair?host=10.0.0.5&token=tok999")
    assertNotNull(deepPair)
    assertEquals("http://10.0.0.5:9387/pair?token=tok999", deepPair!!.fullUrl)
    assertTrue(deepPair.isPairing)

    val deepRemote = TargetResolver.parseTarget("meetingpanel://remote?host=172.16.4.8")
    assertNotNull(deepRemote)
    assertEquals("http://172.16.4.8:9387/remote", deepRemote!!.fullUrl)
    assertFalse(deepRemote.isPairing)
  }

  @Test
  fun parseTargetRejectsDomainsPublicIpsWrongPortAndTamperedLinks() {
    assertNull(TargetResolver.parseTarget(""))
    assertNull(TargetResolver.parseTarget("example.com"))
    assertNull(TargetResolver.parseTarget("8.8.8.8"))
    assertNull(TargetResolver.parseTarget("http://8.8.8.8:9387/remote"))
    assertNull(TargetResolver.parseTarget("http://192.168.0.10:80/remote"))
    assertNull(TargetResolver.parseTarget("http://192.168.0.10/remote"))
    assertNull(TargetResolver.parseTarget("https://192.168.0.10:9387/remote"))
    assertNull(TargetResolver.parseTarget("http://user@192.168.0.10:9387/remote"))
    assertNull(TargetResolver.parseTarget("http://192.168.0.10:9387/app.html"))
    assertNull(TargetResolver.parseTarget("http://192.168.0.10:9387/overlay.html"))
    assertNull(TargetResolver.parseTarget("meetingpanel://pair?host=8.8.8.8&token=abc"))
    assertNull(TargetResolver.parseTarget("meetingpanel://pair?host=192.168.0.10"))
    assertNull(TargetResolver.parseTarget("javascript:alert(1)"))
    assertNull(TargetResolver.parseTarget("file:///etc/passwd"))
  }

  @Test
  fun webViewGuardBlocksRedirectsAndLocalhostOnlyRoutes() {
    assertTrue(TargetResolver.isWebViewNavigationAllowed("http://192.168.0.10:9387/remote", "192.168.0.10"))
    assertTrue(TargetResolver.isWebViewNavigationAllowed("http://192.168.0.10:9387/pair?token=xyz", "192.168.0.10"))
    assertTrue(TargetResolver.isWebViewNavigationAllowed("about:blank", "192.168.0.10"))

    // Redirect to another LAN IP or external host blocked
    assertFalse(TargetResolver.isWebViewNavigationAllowed("http://192.168.0.99:9387/remote", "192.168.0.10"))
    assertFalse(TargetResolver.isWebViewNavigationAllowed("http://8.8.8.8:9387/remote", "192.168.0.10"))
    assertFalse(TargetResolver.isWebViewNavigationAllowed("https://192.168.0.10:9387/remote", "192.168.0.10"))
    assertFalse(TargetResolver.isWebViewNavigationAllowed("http://192.168.0.10:8080/remote", "192.168.0.10"))

    // Localhost-only server routes blocked
    assertFalse(TargetResolver.isWebViewNavigationAllowed("http://192.168.0.10:9387/app.html", "192.168.0.10"))
    assertFalse(TargetResolver.isWebViewNavigationAllowed("http://192.168.0.10:9387/overlay.html", "192.168.0.10"))
    assertFalse(TargetResolver.isWebViewNavigationAllowed("http://192.168.0.10:9387/api/shutdown", "192.168.0.10"))
    assertFalse(TargetResolver.isWebViewNavigationAllowed("http://192.168.0.10:9387/api/settings", "192.168.0.10"))
    assertFalse(TargetResolver.isWebViewNavigationAllowed("http://192.168.0.10:9387/api/pair/token", "192.168.0.10"))
  }

  @Test
  fun deviceStorageEncodesOnlyPrivateIpsUpToFiveAndPreservesAliasesSafely() {
    val encoded =
      DeviceStorage.encodePcs(
        listOf(
          SavedPc("192.168.0.10", 10L, alias = "Salão\nPrincipal|1", lastMeetingLabel = "14-20 DE DEZEMBRO · Nossa Vida"),
          SavedPc("8.8.8.8", 20L, alias = "Externo"),
          SavedPc("10.0.0.1", 30L),
          SavedPc("10.0.0.2", 40L),
          SavedPc("10.0.0.3", 50L),
          SavedPc("10.0.0.4", 60L),
          SavedPc("10.0.0.5", 70L),
        )
      )
    val decoded = DeviceStorage.decodePcs(encoded)
    assertEquals(5, decoded.size)
    assertFalse(decoded.any { it.host == "8.8.8.8" })
    assertEquals("192.168.0.10", decoded.first().host)
    assertEquals("Salão Principal|1", decoded.first().alias)
    assertEquals("14-20 DE DEZEMBRO · Nossa Vida", decoded.first().lastMeetingLabel)
  }

  @Test
  fun deviceStorageDecodesLegacyV1FormatGracefully() {
    val legacy = "192.168.0.10|1700000000\n10.0.0.5|1700000100"
    val decoded = DeviceStorage.decodePcs(legacy)
    assertEquals(2, decoded.size)
    assertEquals("192.168.0.10", decoded[0].host)
    assertEquals("", decoded[0].alias)
    assertEquals("", decoded[0].lastMeetingLabel)
  }
}
