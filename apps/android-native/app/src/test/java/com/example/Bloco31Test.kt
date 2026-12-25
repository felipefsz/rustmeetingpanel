package com.example

import com.example.core.PostQueuePolicy
import java.io.File
import java.net.ConnectException
import java.net.SocketTimeoutException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Bloco 31 (correções dos críticos eng/design): timeout total real,
 * rota lenta sem cap, fila epoch com rollback/undo do dono, backoff
 * só após parse, selo POLLING visível e teto em TODA folha modal.
 */
class Bloco31Test {

  @Test
  fun postTimeoutDownIsThreeSecondsTotal() {
    val down = PostQueuePolicy.postTimeouts(downAtExecution = true)
    assertEquals(3_000L, down.totalMs)
    assertEquals(3_000L, down.connectMs)
    val up = PostQueuePolicy.postTimeouts(downAtExecution = false)
    assertEquals(15_000L, up.totalMs)
    assertEquals(5_000L, up.connectMs)
  }

  @Test
  fun operateTimeoutDownCapsOnlyConnectNotSlowRoute() {
    val slow = PostQueuePolicy.operateTimeouts(downAtExecution = true, callerTimeoutMs = 45_000)
    assertEquals(3_000L, slow.connectMs)
    assertEquals(45_000L, slow.totalMs) // rota lenta não vira "sem conexão" em 8 s
    val up = PostQueuePolicy.operateTimeouts(downAtExecution = false, callerTimeoutMs = 10_000)
    assertEquals(5_000L, up.connectMs)
    assertEquals(10_000L, up.totalMs)
  }

  @Test
  fun onlyConnectFailureDiscardsQueue() {
    assertEquals(
      PostQueuePolicy.NetworkFailure.UNREACHABLE,
      PostQueuePolicy.classifyNetworkFailure(ConnectException("refused")),
    )
    assertEquals(
      PostQueuePolicy.NetworkFailure.UNREACHABLE,
      PostQueuePolicy.classifyNetworkFailure(SocketTimeoutException("connect timed out")),
    )
    // Leitura estourou: PC pode ter executado — não descarta a fila.
    assertEquals(
      PostQueuePolicy.NetworkFailure.TIMEOUT,
      PostQueuePolicy.classifyNetworkFailure(SocketTimeoutException("timeout")),
    )
  }

  @Test
  fun rollbackOnlyLatestAndOnlyWithoutNewerServerRevision() {
    assertTrue(PostQueuePolicy.shouldRollback(3, 3, 10L, 10L))
    assertFalse(PostQueuePolicy.shouldRollback(2, 3, 10L, 10L)) // toque novo na fila manda
    assertFalse(PostQueuePolicy.shouldRollback(3, 3, 11L, 10L)) // SSE entregou revisão nova
    assertFalse(PostQueuePolicy.shouldRollback(3, 3, 10L, null))
  }

  @Test
  fun undoClearsOnlyForItsOwner() {
    assertTrue(PostQueuePolicy.shouldClearUndo(undoSeq = 3, postSeq = 3))
    assertFalse(PostQueuePolicy.shouldClearUndo(undoSeq = 4, postSeq = 3))
    assertFalse(PostQueuePolicy.shouldClearUndo(undoSeq = 0, postSeq = 0))
  }

  private fun mainSources(): List<File> {
    val roots =
      listOf(File("src/main/java"), File("app/src/main/java"))
        .filter { it.isDirectory }
    assertTrue("src/main/java não achado de ${File(".").absolutePath}", roots.isNotEmpty())
    return roots.first().walkTopDown().filter { it.extension == "kt" }.toList()
  }

  @Test
  fun everyModalSheetHasHeightCap() {
    val sources = mainSources()
    val sheets = sources.sumOf { it.readText().split("ModalBottomSheet(").size - 1 }
    val caps =
      sources
        .filter { it.name != "SheetCap.kt" }
        .sumOf { it.readText().split(".sheetCap()").size - 1 }
    assertTrue("sheets=$sheets", sheets >= 16)
    assertEquals("toda folha modal com teto 92%", sheets, caps)
    // Teto, não altura forçada gigante.
    val lower =
      sources.first { it.name == "RemoteLowerCard.kt" }.readText()
    assertFalse(lower.contains(".fillMaxHeight(0.92f)"))
  }

  @Test
  fun pollingSealVisibleAndNoticePausesBehindSheet() {
    val screen = mainSources().first { it.name == "RemoteNativeScreen.kt" }.readText()
    assertTrue(screen.contains("RemoteConnection.POLLING -> context.str(R.string.seal_polling)"))
    assertTrue(screen.contains("SheetVisibility.openCount == 0"))
    assertTrue(screen.contains("sticky = true"))
    // Backoff do coletor só reseta depois do ingest (não antes do parse).
    val collect = screen.substringAfter("api.events(host).conflate().collect")
    val beforeParse = collect.substringBefore("val receiptWallMs")
    assertFalse(beforeParse.contains("restartDelayMs = 1_000L"))
  }
}
