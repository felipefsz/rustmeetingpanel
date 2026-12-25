package com.example

import com.example.core.DownloadFailureKind
import com.example.core.UPDATE_DOWNLOAD_FIRST_BYTE_TIMEOUT_SECONDS
import com.example.core.UPDATE_DOWNLOAD_MAX_ATTEMPTS
import com.example.core.classifyDownloadFailure
import com.example.core.downloadPercentOrNull
import com.example.core.isRetryableDownloadFailure
import com.example.core.updateDownloadBackoffMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bloco 25 frente C: retry/backoff, erro classificado e "conectando"
 *  indeterminado até o 1º chunk no download da atualização (nightly.link). */
class UpdateDownloadRetryTest {

  @Test
  fun backoffAndAttemptsMirrorDesktop() {
    assertEquals(3, UPDATE_DOWNLOAD_MAX_ATTEMPTS)
    assertEquals(1_000L, updateDownloadBackoffMs(1))
    assertEquals(3_000L, updateDownloadBackoffMs(2))
    assertEquals(0L, updateDownloadBackoffMs(3))
    // 1º byte precisa outlastar o redirect lento do nightly.link.
    assertTrue(UPDATE_DOWNLOAD_FIRST_BYTE_TIMEOUT_SECONDS >= 60L)
  }

  @Test
  fun onlyTransientFailuresRetry() {
    for (kind in
      listOf(
        DownloadFailureKind.DNS,
        DownloadFailureKind.CONNECT,
        DownloadFailureKind.TIMEOUT,
        DownloadFailureKind.TLS,
        DownloadFailureKind.BODY,
      )) {
      assertTrue("$kind", isRetryableDownloadFailure(kind, null))
    }
    assertTrue(isRetryableDownloadFailure(DownloadFailureKind.HTTP, 429))
    assertTrue(isRetryableDownloadFailure(DownloadFailureKind.HTTP, 502))
    assertTrue(isRetryableDownloadFailure(DownloadFailureKind.HTTP, 503))
    assertFalse(isRetryableDownloadFailure(DownloadFailureKind.HTTP, 404))
    assertFalse(isRetryableDownloadFailure(DownloadFailureKind.HTTP, 403))
    for (kind in
      listOf(
        DownloadFailureKind.TLS_CERTIFICATE,
        DownloadFailureKind.REDIRECT,
        DownloadFailureKind.TOO_LARGE,
        DownloadFailureKind.LOCAL_IO,
        DownloadFailureKind.UNKNOWN,
      )) {
      assertFalse("$kind", isRetryableDownloadFailure(kind, null))
    }
  }

  @Test
  fun classificationByCauseChain() {
    fun classify(classes: List<String>, messages: List<String>, http: Int? = null) =
      classifyDownloadFailure(classes, messages, http)

    // HTTP presente = servidor respondeu, qualquer que seja a causa.
    assertEquals(
      DownloadFailureKind.HTTP,
      classify(listOf("java.io.IOException"), listOf("HTTP 404"), 404),
    )
    assertEquals(
      DownloadFailureKind.DNS,
      classify(
        listOf("java.net.UnknownHostException"),
        listOf("Unable to resolve host \"nightly.link\": No address associated with hostname"),
      ),
    )
    assertEquals(
      DownloadFailureKind.CONNECT,
      classify(
        listOf("java.net.ConnectException"),
        listOf("Failed to connect to nightly.link/1.2.3.4:443"),
      ),
    )
    assertEquals(
      DownloadFailureKind.TIMEOUT,
      classify(listOf("java.net.SocketTimeoutException"), listOf("timeout")),
    )
    assertEquals(
      DownloadFailureKind.TLS_CERTIFICATE,
      classify(
        listOf("javax.net.ssl.SSLHandshakeException", "java.security.cert.CertPathValidatorException"),
        listOf("Trust anchor for certification path not found"),
      ),
    )
    assertEquals(
      DownloadFailureKind.TLS,
      classify(listOf("javax.net.ssl.SSLException"), listOf("Read error: ssl handshake aborted")),
    )
    // Corpo cortado no meio do ZIP: recomeça do zero, digest prova.
    assertEquals(
      DownloadFailureKind.BODY,
      classify(listOf("java.io.EOFException"), listOf("unexpected end of stream")),
    )
    assertEquals(
      DownloadFailureKind.BODY,
      classify(listOf("java.net.SocketException"), listOf("Connection reset")),
    )
    assertEquals(
      DownloadFailureKind.UNKNOWN,
      classify(listOf("java.io.IOException"), listOf("something entirely new")),
    )
  }

  @Test
  fun percentOnlyAfterFirstChunk() {
    // Conectando/esperando redirect: indeterminado, nunca 0% parado.
    assertNull(downloadPercentOrNull(0L, 3_500_000L))
    assertNull(downloadPercentOrNull(0L, 0L))
    assertNull(downloadPercentOrNull(100L, 0L))
    // 1º chunk chegou: percentual real (pode ser 0% de verdade).
    assertEquals(0, downloadPercentOrNull(64L, 3_500_000L))
    assertEquals(50, downloadPercentOrNull(1_750_000L, 3_500_000L))
    assertEquals(100, downloadPercentOrNull(3_500_000L, 3_500_000L))
    assertEquals(100, downloadPercentOrNull(9_999_999L, 3_500_000L))
  }
}
