package com.example.update

import android.content.Context
import com.example.BuildConfig
import com.example.core.InstalledBuild
import com.example.core.UpdateChannel
import com.example.core.UpdateOffer
import com.example.core.canInstallNow
import com.example.data.DevicePrefsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class UpdateUiState(
  val channel: UpdateChannel = UpdateChannel.STABLE,
  val wifiOnly: Boolean = true,
  val reduceTransparency: Boolean = false,
  val checking: Boolean = false,
  val offer: UpdateOffer? = null,
  /** Mensagem normal do canal ("já está na mais recente", "nada aqui ainda"). */
  val statusMessage: String? = null,
  val errorMessage: String? = null,
  val downloading: Boolean = false,
  val downloadPercent: Int? = null,
  val dismissedIdentity: String = "",
  val lastInstallResult: String? = null,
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
    )

  init {
    refreshInstallPermission()
    prefsLoadJob =
      scope.launch {
        val channel = UpdateChannel.fromId(prefs.updateChannelId.first())
        val wifiOnly = prefs.updateWifiOnly.first()
        val reduceTransparency = prefs.reduceTransparency.first()
        val dismissed = prefs.dismissedUpdateIdentity.first()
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
      val text =
        if (status == android.content.pm.PackageInstaller.STATUS_SUCCESS) {
          "Atualização instalada."
        } else {
          "A instalação não foi concluída${if (message.isNotBlank()) ": $message" else "."}"
        }
      _state.update { it.copy(lastInstallResult = text) }
    }
  }

  fun setChannel(channel: UpdateChannel) {
    channelGeneration++
    checkJob?.cancel()
    _state.update {
      it.copy(
        channel = channel,
        offer = null,
        statusMessage = null,
        errorMessage = null,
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
    scope.launch { prefs.setDismissedUpdateIdentity(offer.identity) }
  }

  /** Check automático espaçado (rate limit do GitHub sem token: 60/h por IP). */
  fun checkIfStale() {
    scope.launch {
      // Prefs (canal salvo) antes de qualquer check automático.
      prefsLoadJob?.join()
      val last = prefs.lastUpdateCheckEpochMs.first()
      if (System.currentTimeMillis() - last < AUTO_CHECK_INTERVAL_MS) return@launch
      check(force = false)
    }
  }

  fun check(force: Boolean) {
    if (checkJob?.isActive == true) return
    val channel = _state.value.channel
    val generation = channelGeneration
    _state.update { it.copy(checking = true, errorMessage = null) }
    checkJob =
      scope.launch {
        try {
          val result = client.check(channel, installed)
          // Canal trocou no meio: descarta o resultado velho.
          if (generation != channelGeneration) return@launch
          when (result) {
            is UpdateCheckResult.Available ->
              _state.update { it.copy(offer = result.offer, statusMessage = null) }
            is UpdateCheckResult.Empty ->
              _state.update { it.copy(offer = null, statusMessage = result.message) }
            is UpdateCheckResult.Failed ->
              _state.update { it.copy(errorMessage = result.message) }
          }
          prefs.setLastUpdateCheckEpochMs(System.currentTimeMillis())
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
          if (generation == channelGeneration) {
            _state.update {
              it.copy(errorMessage = "Não foi possível verificar agora. Tente de novo.")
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
          errorMessage =
            "Atualização pausada durante a reunião. Ela fica disponível aqui na aba Mais quando terminar."
        )
      }
      return
    }
    if (_state.value.wifiOnly && !isOnWifi(context)) {
      _state.update {
        it.copy(
          errorMessage =
            "Download só no Wi-Fi está ligado e este aparelho não está no Wi-Fi. Conecte ou desligue a opção abaixo."
        )
      }
      return
    }
    if (!canRequestInstalls(context)) {
      _state.update {
        it.copy(
          needsInstallPermission = true,
          errorMessage =
            "Permita instalar apps do Meeting Panel nas configurações do Android para atualizar por aqui."
        )
      }
      return
    }
    val generation = channelGeneration
    _state.update { it.copy(downloading = true, downloadPercent = 0, errorMessage = null) }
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
              val percent =
                if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else null
              _state.update { it.copy(downloadPercent = percent) }
            }
          when (outcome) {
            InstallOutcome.SentToSystem ->
              _state.update {
                it.copy(statusMessage = "Confirme a instalação na tela do Android.")
              }
            is InstallOutcome.Refused ->
              _state.update { it.copy(errorMessage = outcome.message) }
          }
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
          _state.update {
            it.copy(errorMessage = "Não foi possível baixar/instalar agora. Tente de novo.")
          }
        } finally {
          _state.update { it.copy(downloading = false, downloadPercent = null) }
          refreshInstallPermission()
        }
      }
  }

  companion object {
    private const val AUTO_CHECK_INTERVAL_MS = 6L * 60 * 60 * 1000
  }
}
