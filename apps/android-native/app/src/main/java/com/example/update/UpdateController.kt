package com.example.update

import android.content.Context
import androidx.annotation.StringRes
import com.example.BuildConfig
import com.example.R
import com.example.core.InstalledBuild
import com.example.core.UpdateChannel
import com.example.core.UpdateOffer
import com.example.core.canInstallNow
import com.example.core.downloadPercentOrNull
import com.example.core.isAutoUpdateCheckDue
import com.example.core.shouldReofferDismissedUpdate
import com.example.data.DevicePrefsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class UpdateUiState(
  val channel: UpdateChannel = UpdateChannel.STABLE,
  val wifiOnly: Boolean = true,
  val reduceTransparency: Boolean = false,
  val checking: Boolean = false,
  val offer: UpdateOffer? = null,
  /** Mensagem normal do canal ("já está na mais recente", "nada aqui ainda").
   *  Resolvida na UI no idioma do app. */
  @StringRes val statusMessageRes: Int? = null,
  @StringRes val errorMessageRes: Int? = null,
  val errorMessageArg: String? = null,
  val downloading: Boolean = false,
  val downloadPercent: Int? = null,
  val dismissedIdentity: String = "",
  @StringRes val lastInstallResultRes: Int? = null,
  val lastInstallResultArg: String? = null,
  /** Android ainda não permite instalar apps deste app (botão p/ configurações). */
  val needsInstallPermission: Boolean = false,
) {
  val installedLabel: String
    get() =
      when {
        BuildConfig.MP_BUILD_RUN_ID > 0L ->
          "v${BuildConfig.MP_VERSION_NAME} · Alpha run ${BuildConfig.MP_BUILD_RUN_ID}"
        else -> "v${BuildConfig.MP_VERSION_NAME}"
      }
}

/**
 * Orquestra check/download/instalação. Regras duras:
 * - nunca baixar/instalar durante a reunião (gate fail-closed);
 * - download só Wi-Fi por padrão (configurável na aba Mais);
 * - nada acontece sem toque do usuário (check automático só avisa).
 */
class UpdateController(
  private val context: Context,
  private val prefs: DevicePrefsRepository,
  private val scope: CoroutineScope,
  private val client: GitHubUpdateClient = GitHubUpdateClient(),
  private val installer: ApkInstaller = ApkInstaller(context),
) {
  private val _state = MutableStateFlow(UpdateUiState())
  val state: StateFlow<UpdateUiState> = _state.asStateFlow()

  private var checkJob: Job? = null
  private var periodicJob: Job? = null
  private var installJob: Job? = null
  private var prefsLoadJob: Job? = null

  /**
   * Token de geração do canal: trocar de canal invalida qualquer check em
   * voo — resultado de geração antiga nunca sobrescreve o canal novo.
   */
  private var channelGeneration: Long = 0L

  val installed: InstalledBuild =
    InstalledBuild(
      version = BuildConfig.MP_VERSION_NAME,
      source = UpdateChannel.fromId(BuildConfig.MP_BUILD_SOURCE),
      runId = BuildConfig.MP_BUILD_RUN_ID.takeIf { it > 0L },
      commitSha = BuildConfig.MP_BUILD_SHA.takeIf { it.isNotBlank() },
      versionCode = BuildConfig.VERSION_CODE.toLong(),
      testSigned = isInstalledTestSigned(context),
    )

  init {
    refreshInstallPermission()
    prefsLoadJob =
      scope.launch {
        val channel = UpdateChannel.fromId(prefs.updateChannelId.first())
        val wifiOnly = prefs.updateWifiOnly.first()
        val reduceTransparency = prefs.reduceTransparency.first()
        val dismissedAt = prefs.dismissedUpdateAtEpochMs.first()
        val dismissed =
          if (shouldReofferDismissedUpdate(dismissedAt, System.currentTimeMillis())) ""
          else prefs.dismissedUpdateIdentity.first()
        _state.update {
          // Se o usuário já trocou de canal antes das prefs carregarem,
          // a escolha dele vence (geração > 0); o resto sempre aplica.
          it.copy(
            channel = if (channelGeneration == 0L) channel else it.channel,
            wifiOnly = wifiOnly,
            reduceTransparency = reduceTransparency,
            dismissedIdentity = dismissed,
          )
        }
      }
    UpdateInstallReceiver.consumeLastResult(context)?.let { (status, message) ->
      if (status == android.content.pm.PackageInstaller.STATUS_SUCCESS) {
        _state.update { it.copy(lastInstallResultRes = R.string.update_installed_ok) }
      } else {
        _state.update {
          it.copy(
            lastInstallResultRes = R.string.update_install_incomplete,
            lastInstallResultArg = if (message.isNotBlank()) ": $message" else ".",
          )
        }
      }
    }
  }

  fun setChannel(channel: UpdateChannel) {
    channelGeneration++
    checkJob?.cancel()
    _state.update {
      it.copy(
        channel = channel,
        offer = null,
        statusMessageRes = null,
        errorMessageRes = null,
        checking = false,
      )
    }
    // Persiste ANTES de verificar: se o app morrer no meio, o canal salvo
    // é o que o usuário escolheu, não o anterior.
    scope.launch {
      prefs.setUpdateChannelId(channel.id)
      check(force = true)
    }
  }

  /** Reconfere a permissão de instalar (voltar das configurações do Android). */
  fun refreshInstallPermission() {
    _state.update { it.copy(needsInstallPermission = !canRequestInstalls(context)) }
  }

  fun setWifiOnly(enabled: Boolean) {
    _state.update { it.copy(wifiOnly = enabled) }
    scope.launch { prefs.setUpdateWifiOnly(enabled) }
  }

  fun setReduceTransparency(enabled: Boolean) {
    _state.update { it.copy(reduceTransparency = enabled) }
    scope.launch { prefs.setReduceTransparency(enabled) }
  }

  fun dismissOffer() {
    val offer = _state.value.offer ?: return
    _state.update { it.copy(dismissedIdentity = offer.identity) }
    scope.launch {
      prefs.setDismissedUpdateIdentity(offer.identity)
      prefs.setDismissedUpdateAtEpochMs(System.currentTimeMillis())
    }
  }

  /** Check automático espaçado (abertura e retorno ao app). */
  fun checkIfStale() {
    scope.launch {
      // Prefs (canal salvo) antes de qualquer check automático.
      prefsLoadJob?.join()
      // Dispensa vencida (3 dias) volta a avisar mesmo sem novo check.
      val dismissedAt = prefs.dismissedUpdateAtEpochMs.first()
      if (
        _state.value.dismissedIdentity.isNotEmpty() &&
          shouldReofferDismissedUpdate(dismissedAt, System.currentTimeMillis())
      ) {
        _state.update { it.copy(dismissedIdentity = "") }
      }
      val last = prefs.lastUpdateCheckEpochMs.first()
      if (!isAutoUpdateCheckDue(last, System.currentTimeMillis())) return@launch
      check(force = false)
    }
  }

  /**
   * App aberto por horas/dias (tablet do salão): acorda de hora em hora e
   * só consulta o GitHub quando a cadência de 6 h vence. Idempotente.
   */
  fun startPeriodicChecks() {
    if (periodicJob?.isActive == true) return
    periodicJob =
      scope.launch {
        while (isActive) {
          delay(PERIODIC_TICK_MS)
          checkIfStale()
        }
      }
  }

  fun check(force: Boolean) {
    if (checkJob?.isActive == true) return
    val channel = _state.value.channel
    val generation = channelGeneration
    _state.update { it.copy(checking = true, errorMessageRes = null) }
    checkJob =
      scope.launch {
        try {
          val result = client.check(channel, installed)
          // Canal trocou no meio: descarta o resultado velho.
          if (generation != channelGeneration) return@launch
          when (result) {
            is UpdateCheckResult.Available ->
              _state.update { it.copy(offer = result.offer, statusMessageRes = null) }
            is UpdateCheckResult.Empty ->
              _state.update { it.copy(offer = null, statusMessageRes = result.messageRes) }
            is UpdateCheckResult.Failed ->
              _state.update { it.copy(errorMessageRes = result.messageRes) }
          }
          prefs.setLastUpdateCheckEpochMs(System.currentTimeMillis())
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
          if (generation == channelGeneration) {
            _state.update {
              it.copy(errorMessageRes = R.string.update_check_failed)
            }
          }
        } finally {
          if (generation == channelGeneration) {
            _state.update { it.copy(checking = false) }
          }
        }
      }
  }

  /**
   * Baixa e instala a oferta atual. [meetingActive] vem de quem chama:
   * false fora de sessão; em sessão, o estado real do PC (null bloqueia).
   * [revalidateMeetingActive] é consultado de novo depois do download,
   * antes do commit — reunião que começou no meio pausa a instalação.
   */
  fun downloadAndInstall(
    meetingActive: Boolean?,
    revalidateMeetingActive: suspend () -> Boolean? = { meetingActive },
  ) {
    val offer = _state.value.offer ?: return
    if (installJob?.isActive == true) return
    if (!canInstallNow(meetingActive)) {
      _state.update {
        it.copy(
          errorMessageRes = R.string.update_paused_meeting
        )
      }
      return
    }
    if (_state.value.wifiOnly && !isOnWifi(context)) {
      _state.update {
        it.copy(
          errorMessageRes = R.string.update_wifi_only_blocked
        )
      }
      return
    }
    if (!canRequestInstalls(context)) {
      _state.update {
        it.copy(
          needsInstallPermission = true,
          errorMessageRes = R.string.update_install_permission
        )
      }
      return
    }
    val generation = channelGeneration
    // null = conectando (indeterminado) até o 1º chunk; nunca 0% parado.
    _state.update { it.copy(downloading = true, downloadPercent = null, errorMessageRes = null) }
    installJob =
      scope.launch {
        try {
          val outcome =
            installer.downloadVerifyAndInstall(
              offer = offer,
              beforeCommit = {
                // Revalida gate + canal/oferta ainda são os mesmos.
                generation == channelGeneration &&
                  _state.value.offer?.identity == offer.identity &&
                  canInstallNow(revalidateMeetingActive())
              },
            ) { downloaded, total ->
              _state.update {
                it.copy(downloadPercent = downloadPercentOrNull(downloaded, total))
              }
            }
          when (outcome) {
            InstallOutcome.SentToSystem ->
              _state.update {
                it.copy(statusMessageRes = R.string.update_confirm_install)
              }
            is InstallOutcome.Refused ->
              _state.update { it.copy(errorMessageRes = outcome.messageRes, errorMessageArg = outcome.messageArg) }
          }
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
          _state.update {
            it.copy(errorMessageRes = R.string.update_download_install_failed)
          }
        } finally {
          _state.update { it.copy(downloading = false, downloadPercent = null) }
          refreshInstallPermission()
        }
      }
  }

  companion object {
    private const val PERIODIC_TICK_MS = 60L * 60 * 1000
  }
}
