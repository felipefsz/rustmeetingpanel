package com.example

import com.example.update.UpdateUiState
import com.example.update.isInstallPendingFresh
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Animação pós-download: depois de baixar, o estado "instalando" fica
 * visível até o resultado real da sessão do PackageInstaller (receiver),
 * o app reiniciar na nova versão ou o teto anti-travado — nunca some em
 * silêncio logo após o download.
 */
class UpdateInstallingTest {

  private fun mainFile(relative: String): File {
    val candidates =
      listOf(File("src/main/$relative"), File("app/src/main/$relative"))
    return candidates.firstOrNull { it.isFile }
      ?: error("$relative não achado de ${File(".").absolutePath}")
  }

  @Test
  fun installingStartsOff() {
    assertFalse(UpdateUiState().installing)
  }

  @Test
  fun installingTurnsOnAfterDownloadAndOffOnSessionResult() {
    val installer =
      mainFile("java/com/example/update/ApkInstaller.kt").readText()
    val controller =
      mainFile("java/com/example/update/UpdateController.kt").readText()
    // Liga só depois de baixar+conferir+revalidar o gate (onInstalling
    // imediatamente antes da entrega da sessão ao sistema).
    assertTrue(installer.contains("onInstalling()"))
    assertTrue(
      installer.indexOf("onInstalling()") <
        installer.indexOf("installViaPackageInstaller(apk)")
    )
    assertTrue(controller.contains("installing = true"))
    // Detecção real do fim: resultado da sessão via receiver, com o
    // processo vivo; sem processo, o resultado persistido na abertura.
    assertTrue(installer.contains("resultListener?.invoke(status, message)"))
    assertTrue(controller.contains("UpdateInstallReceiver.resultListener"))
    assertTrue(controller.contains("applyInstallResult(status, message)"))
    // Teto anti-travado se nenhum resultado chegar.
    assertTrue(controller.contains("INSTALLING_WATCH_MS"))
    // Toque duplo durante a instalação não recomeça o fluxo.
    assertTrue(controller.contains("_state.value.installAwaitingResult) return"))
  }

  @Test
  fun awaitingResultGuardSurvivesAnimationCapAndProcessDeath() {
    assertFalse(UpdateUiState().installAwaitingResult)
    val installer =
      mainFile("java/com/example/update/ApkInstaller.kt").readText()
    val controller =
      mainFile("java/com/example/update/UpdateController.kt").readText()
    // Teto apaga só a animação; a guarda contra sessão duplicada fica.
    assertTrue(controller.contains("_state.value.installAwaitingResult) return"))
    assertTrue(controller.contains("delay(INSTALLING_WATCH_MS)"))
    assertTrue(
      controller.contains("_state.update { it.copy(installing = false) }")
    )
    // Processo morto com confirmação pendente: pending persistido no
    // commit, restaurado na abertura, limpo no resultado final.
    assertTrue(installer.contains("markInstallPending(context)"))
    assertTrue(controller.contains("hasFreshInstallPending(context)"))
    assertTrue(installer.contains(".remove(KEY_PENDING_AT)"))
    // Resultado com commit(): apply() assíncrono morria com o processo.
    assertTrue(installer.contains(".commit()"))
    assertFalse(installer.contains(".apply()"))
    // Listener estático desregistra com o scope: não vaza o controller
    // nem consome o resultado depois do fim da Activity.
    assertTrue(controller.contains("invokeOnCompletion"))
    assertTrue(
      controller.contains("UpdateInstallReceiver.resultListener === listener")
    )
    // Sucesso limpa a oferta obsoleta (sem reinício, não reinstala).
    assertTrue(controller.contains("offer = null,"))
  }

  @Test
  fun installPendingFreshnessWindow() {
    val now = 10_000_000L
    assertTrue(isInstallPendingFresh(now - 1_000, now))
    assertTrue(isInstallPendingFresh(now + 60_000, now)) // relógio p/ trás
    assertFalse(isInstallPendingFresh(now - 61L * 60 * 1000, now))
    assertFalse(isInstallPendingFresh(0L, now))
  }

  @Test
  fun installingUiAndStringsPtEn() {
    val ui = mainFile("java/com/example/ui/update/UpdateUi.kt").readText()
    assertTrue(ui.contains("InstallingStatus()"))
    assertTrue(ui.contains("\"update_installing\""))
    assertTrue(ui.contains("\"update_installing_section\""))
    assertTrue(ui.contains("R.string.update_installing_detail"))
    // Reduced motion: animações do sistema desligadas => barra parada.
    assertTrue(ui.contains("ANIMATOR_DURATION_SCALE"))
    for (values in listOf("values", "values-en")) {
      val strings = mainFile("res/$values/strings.xml").readText()
      assertTrue("$values sem update_installing", strings.contains("name=\"update_installing\""))
      assertTrue(
        "$values sem update_installing_detail",
        strings.contains("name=\"update_installing_detail\""),
      )
    }
  }
}
