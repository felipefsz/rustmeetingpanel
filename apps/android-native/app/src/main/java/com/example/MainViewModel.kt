package com.example

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.Legal
import com.example.data.DevicePrefsRepository
import com.example.data.SavedPc
import com.example.network.CalendarInfo
import com.example.network.LanProber
import com.example.network.MeetingContentApi
import com.example.network.MeetingContentClient
import com.example.network.PreflightFetchResult
import com.example.network.PreflightReport
import com.example.network.SessionCheckResult
import com.example.network.SessionCookieStore
import com.example.network.TargetResolver
import com.example.system.ShortcutSync
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ShellRoute {
  data class Onboarding(val reopenedFromHelp: Boolean = false) : ShellRoute

  /** Gate de termos (bloco 34): antes do onboarding/conexão. */
  data class LegalGate(val firstRun: Boolean) : ShellRoute

  data object Connect : ShellRoute

  data object QrScanner : ShellRoute

  data class RemoteSession(
    val url: String,
    val host: String,
    val isPairing: Boolean,
  ) : ShellRoute

  data object PreviewSession : ShellRoute
}

enum class HomeTab {
  CONNECTION,
  PREFLIGHT,
}

sealed interface PreflightUiState {
  data object Idle : PreflightUiState

  data object Loading : PreflightUiState

  data class Loaded(
    val host: String,
    val preflight: PreflightReport?,
    val calendar: CalendarInfo?,
  ) : PreflightUiState

  data class NeedsPairing(val host: String) : PreflightUiState

  data class Unreachable(val host: String) : PreflightUiState
}

data class ConnectFeedback(
  @param:StringRes val messageRes: Int,
  val isError: Boolean,
)

enum class StepStatus {
  IDLE,
  RUNNING,
  PASSED,
  FAILED,
}

data class ConnectionTestState(
  val isRunning: Boolean = false,
  val targetHost: String? = null,
  val wifiStatus: StepStatus = StepStatus.IDLE,
  val pcStatus: StepStatus = StepStatus.IDLE,
  val sessionStatus: StepStatus = StepStatus.IDLE,
  val sessionValid: Boolean? = null,
  val needsAddressHint: Boolean = false,
)

data class MainUiState(
  val route: ShellRoute = ShellRoute.Connect,
  val onboardingReady: Boolean = false,
  val onboardingSeen: Boolean = false,
  val hasWifi: Boolean = true,
  val targetInput: String = "",
  val isConnecting: Boolean = false,
  val feedback: ConnectFeedback? = null,
  val savedPcs: List<SavedPc> = emptyList(),
  val reachability: Map<String, Boolean?> = emptyMap(),
  val sessionValidity: Map<String, Boolean?> = emptyMap(),
  val showIpInSavedList: Boolean = false,
  val isDiscoveringLan: Boolean = false,
  val hasScannedLanOnce: Boolean = false,
  val discoveredHosts: List<String> = emptyList(),
  val connectionTest: ConnectionTestState = ConnectionTestState(),
  val keepScreenOn: Boolean = false,
  val biometricLockEnabled: Boolean = false,
  val liveNotificationEnabled: Boolean = false,
  /** Tema do aparelho: "system" | "light" | "dark" (persistido, sincroniza c/ /remote). */
  val themeChoice: String = "",
  /** Idioma do app: null = ainda carregando do disco (splash segura). */
  val languageChoice: String? = null,
  val activeHomeTab: HomeTab = HomeTab.CONNECTION,
  val preflightState: PreflightUiState = PreflightUiState.Idle,
) {
  val quickReconnectPc: SavedPc?
    get() = savedPcs.firstOrNull { reachability[it.host] == true }

  fun aliasOrHost(host: String): String =
    savedPcs.firstOrNull { it.host == host }?.alias?.takeIf { it.isNotBlank() } ?: host
}

private object NoOpShortcutSync : ShortcutSync {
  override fun syncShortcuts(savedPcs: List<SavedPc>) = Unit
}

class MainViewModel(
  private val prefs: DevicePrefsRepository,
  private val lanProber: LanProber,
  private val cookieStore: SessionCookieStore,
  private val meetingContentClient: MeetingContentClient = MeetingContentApi(),
  private val shortcutSync: ShortcutSync = NoOpShortcutSync,
) : ViewModel() {

  private val _uiState = MutableStateFlow(MainUiState(hasWifi = lanProber.hasActiveNetwork()))
  val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

  private var prefilledOnce = false
  private var hasHandledDeepLink = false
  // Link/QR que chegou durante o gate de termos: processa após o aceite.
  private var pendingLegalDeepLink: String? = null
  private var pendingLegalQrShortcut = false
  private var discoverJob: Job? = null
  private var testJob: Job? = null
  private var preflightJob: Job? = null

  init {
    viewModelScope.launch {
      val seen = prefs.onboardingSeen.first()
      val bioEnabled = prefs.biometricLockEnabled.first()
      val termsAccepted = prefs.acceptedTermsVersion.first()
      _uiState.update { state ->
        val nextRoute =
          when {
            // Termos primeiro: 1ª vez ou versão nova após atualização.
            Legal.needsAcceptance(termsAccepted) && state.route == ShellRoute.Connect ->
              ShellRoute.LegalGate(firstRun = !seen)
            !seen && !hasHandledDeepLink && state.route == ShellRoute.Connect ->
              ShellRoute.Onboarding(reopenedFromHelp = false)
            else -> state.route
          }
        state.copy(
          onboardingSeen = seen,
          biometricLockEnabled = bioEnabled,
          onboardingReady = true,
          route = nextRoute,
        )
      }
    }

    // Bloco 27: distinctUntilChanged em todos os coletores — o
    // DataStore reemite TODOS os flows a cada preferência gravada
    // (ex.: tema/keepScreenOn nas configurações do remote) e o
    // callback de rede repete o mesmo valor; sem isto, savedPcs
    // reemitido disparava probe de rede + update do uiState global
    // (recompõe a raiz e a tela remota) sem nada ter mudado.
    viewModelScope.launch {
      lanProber.hasWifiFlow.distinctUntilChanged().collect { wifiActive ->
        _uiState.update { it.copy(hasWifi = wifiActive) }
        if (wifiActive && _uiState.value.route == ShellRoute.Connect) {
          refreshSavedReachability()
        }
      }
    }

    viewModelScope.launch {
      prefs.savedPcs.distinctUntilChanged().collect { pcs ->
        shortcutSync.syncShortcuts(pcs)
        _uiState.update { state ->
          val nextInput =
            if (!prefilledOnce && state.targetInput.isBlank() && pcs.isNotEmpty()) {
              prefilledOnce = true
              pcs.first().host
            } else {
              prefilledOnce = true
              state.targetInput
            }
          state.copy(savedPcs = pcs, targetInput = nextInput)
        }
        probeSavedPcs(pcs)
      }
    }

    viewModelScope.launch {
      prefs.keepScreenOn.distinctUntilChanged().collect { keepOn ->
        _uiState.update { it.copy(keepScreenOn = keepOn) }
      }
    }

    viewModelScope.launch {
      prefs.biometricLockEnabled.distinctUntilChanged().collect { enabled ->
        _uiState.update { it.copy(biometricLockEnabled = enabled) }
      }
    }

    viewModelScope.launch {
      prefs.liveNotificationEnabled.distinctUntilChanged().collect { enabled ->
        _uiState.update { it.copy(liveNotificationEnabled = enabled) }
      }
    }

    viewModelScope.launch {
      prefs.themeChoice.distinctUntilChanged().collect { choice ->
        _uiState.update { it.copy(themeChoice = choice) }
      }
    }

    viewModelScope.launch {
      // Falha de leitura não pode travar a splash: cai p/ sistema.
      runCatching {
        prefs.languageChoice.distinctUntilChanged().collect { choice ->
          _uiState.update { it.copy(languageChoice = choice) }
        }
      }.onFailure {
        _uiState.update { state ->
          if (state.languageChoice == null) state.copy(languageChoice = "system") else state
        }
      }
    }
  }

  fun onTargetInputChange(value: String) {
    // Nunca exibe "Endereço inválido" enquanto o usuário digita; valida somente ao Conectar/Colar.
    _uiState.update { it.copy(targetInput = value, feedback = null) }
  }

  fun showFeedback(@StringRes messageRes: Int, isError: Boolean) {
    _uiState.update { it.copy(feedback = ConnectFeedback(messageRes, isError)) }
  }

  fun openOnboardingFromHelp() {
    _uiState.update { it.copy(route = ShellRoute.Onboarding(reopenedFromHelp = true)) }
  }

  fun openPreviewSession() {
    discoverJob?.cancel()
    _uiState.update { it.copy(route = ShellRoute.PreviewSession, isDiscoveringLan = false) }
  }

  fun acceptLegalTerms() {
    viewModelScope.launch { prefs.setAcceptedTermsVersion(Legal.TERMS_VERSION) }
    val deepLink = pendingLegalDeepLink
    pendingLegalDeepLink = null
    if (deepLink != null) {
      handleDeepLink(deepLink)
      return
    }
    if (pendingLegalQrShortcut) {
      pendingLegalQrShortcut = false
      handleOpenQrShortcut()
      return
    }
    _uiState.update { state ->
      val next =
        if (!state.onboardingSeen && !hasHandledDeepLink) {
          ShellRoute.Onboarding(reopenedFromHelp = false)
        } else {
          ShellRoute.Connect
        }
      state.copy(route = next)
    }
  }

  fun completeOnboarding() {
    viewModelScope.launch { prefs.setOnboardingSeen(true) }
    _uiState.update { it.copy(onboardingSeen = true, route = ShellRoute.Connect) }
  }

  fun handleOpenQrShortcut() {
    if (_uiState.value.route is ShellRoute.LegalGate) {
      pendingLegalQrShortcut = true
      return
    }
    hasHandledDeepLink = true
    discoverJob?.cancel()
    _uiState.update {
      it.copy(
        onboardingReady = true,
        route = ShellRoute.QrScanner,
        feedback = null,
        isDiscoveringLan = false,
      )
    }
  }

  fun openQrScanner() {
    discoverJob?.cancel()
    _uiState.update {
      it.copy(
        route = ShellRoute.QrScanner,
        feedback = null,
        isDiscoveringLan = false,
      )
    }
  }

  fun closeQrScanner() {
    _uiState.update { it.copy(route = ShellRoute.Connect) }
  }

  fun returnToConnect() {
    _uiState.update { it.copy(route = ShellRoute.Connect, isConnecting = false) }
    refreshSavedReachability()
  }

  fun setKeepScreenOn(enabled: Boolean) {
    viewModelScope.launch { prefs.setKeepScreenOn(enabled) }
  }

  fun setBiometricLockEnabled(enabled: Boolean) {
    viewModelScope.launch { prefs.setBiometricLockEnabled(enabled) }
  }

  fun setLiveNotificationEnabled(enabled: Boolean) {
    viewModelScope.launch { prefs.setLiveNotificationEnabled(enabled) }
  }

  fun setLanguageChoice(choice: String) {
    if (choice !in setOf("system", "pt", "en")) return
    // Aplica na hora (recompõe localizado); persiste em seguida.
    _uiState.update { it.copy(languageChoice = choice) }
    viewModelScope.launch { prefs.setLanguageChoice(choice) }
  }

  fun setThemeChoice(choice: String) {
    if (choice !in setOf("system", "light", "dark")) return
    _uiState.update { it.copy(themeChoice = choice) }
    viewModelScope.launch { prefs.setThemeChoice(choice) }
  }

  fun selectHomeTab(tab: HomeTab) {
    _uiState.update { it.copy(activeHomeTab = tab) }
    if (tab == HomeTab.PREFLIGHT) {
      val current = _uiState.value.preflightState
      if (current is PreflightUiState.Idle || current is PreflightUiState.Unreachable) {
        refreshPreflight()
      }
    }
  }

  fun refreshPreflight(hostOverride: String? = null) {
    val state = _uiState.value
    val candidateHost =
      hostOverride?.trim()?.takeIf { TargetResolver.isPrivateIpv4(it) }
        ?: TargetResolver.parseTarget(state.targetInput)?.host
        ?: state.quickReconnectPc?.host
        ?: state.savedPcs.firstOrNull()?.host

    if (candidateHost == null) {
      _uiState.update { it.copy(preflightState = PreflightUiState.Idle) }
      return
    }

    preflightJob?.cancel()
    _uiState.update { it.copy(preflightState = PreflightUiState.Loading) }
    preflightJob =
      viewModelScope.launch {
        val cookie = cookieStore.getCookieHeader(candidateHost)
        when (val result = meetingContentClient.fetchPreflightAndCalendar(candidateHost, cookie)) {
          is PreflightFetchResult.Loaded -> {
            _uiState.update { cur ->
              cur.copy(
                reachability = cur.reachability + (candidateHost to true),
                sessionValidity =
                  if (result.preflight != null) cur.sessionValidity + (candidateHost to true)
                  else cur.sessionValidity,
                preflightState =
                  PreflightUiState.Loaded(
                    host = result.host,
                    preflight = result.preflight,
                    calendar = result.calendar,
                  ),
              )
            }
          }
          PreflightFetchResult.Unauthorized -> {
            _uiState.update { cur ->
              cur.copy(
                reachability = cur.reachability + (candidateHost to true),
                sessionValidity = cur.sessionValidity + (candidateHost to false),
                preflightState = PreflightUiState.NeedsPairing(candidateHost),
              )
            }
          }
          PreflightFetchResult.Unreachable -> {
            _uiState.update { cur ->
              cur.copy(preflightState = PreflightUiState.Unreachable(candidateHost))
            }
          }
        }
      }
  }

  fun toggleShowIpInSavedList() {
    _uiState.update { it.copy(showIpInSavedList = !it.showIpInSavedList) }
  }

  fun renamePc(host: String, alias: String) {
    viewModelScope.launch { prefs.updatePcAlias(host, alias) }
  }

  fun forgetPc(host: String) {
    unpairPc(host)
  }

  fun unpairPc(host: String) {
    cookieStore.clearSessionCookies(host)
    viewModelScope.launch { prefs.forgetPc(host) }
    _uiState.update { state ->
      val nextInput = if (state.targetInput.trim() == host) "" else state.targetInput
      state.copy(
        targetInput = nextInput,
        reachability = state.reachability - host,
        sessionValidity = state.sessionValidity - host,
      )
    }
  }

  fun pasteFromClipboard(rawText: String?) {
    val trimmed = rawText?.trim().orEmpty()
    if (trimmed.isEmpty()) {
      _uiState.update {
        it.copy(feedback = ConnectFeedback(R.string.err_clipboard_empty, isError = true))
      }
      return
    }
    val resolved = TargetResolver.parseTarget(trimmed)
    if (resolved == null) {
      _uiState.update {
        it.copy(feedback = ConnectFeedback(R.string.err_invalid_target, isError = true))
      }
      return
    }
    if (!resolved.isPairing) {
      _uiState.update { it.copy(targetInput = resolved.host, feedback = null) }
    }
    connect(trimmed)
  }

  fun discoverLanPcs() {
    if (_uiState.value.isDiscoveringLan) return
    if (!lanProber.hasActiveNetwork()) {
      _uiState.update {
        it.copy(
          hasWifi = false,
          feedback = ConnectFeedback(R.string.err_no_wifi, isError = true),
        )
      }
      return
    }

    discoverJob?.cancel()
    _uiState.update {
      it.copy(
        isDiscoveringLan = true,
        hasScannedLanOnce = true,
        discoveredHosts = emptyList(),
        feedback = null,
      )
    }

    discoverJob =
      viewModelScope.launch {
        val foundList =
          lanProber.discoverLanPcs { foundIp ->
            _uiState.update { state ->
              state.copy(discoveredHosts = (state.discoveredHosts + foundIp).distinct())
            }
          }
        _uiState.update { state ->
          val merged = (state.discoveredHosts + foundList).distinct()
          state.copy(isDiscoveringLan = false, discoveredHosts = merged)
        }
      }
  }

  fun selectDiscoveredHost(host: String) {
    if (!TargetResolver.isPrivateIpv4(host)) return
    _uiState.update {
      it.copy(
        targetInput = host,
        feedback = null,
        reachability = it.reachability + (host to true),
      )
    }
  }

  fun runConnectionTest() {
    if (_uiState.value.connectionTest.isRunning) return
    val typedHost = TargetResolver.parseTarget(_uiState.value.targetInput)?.host
    val candidateHost = typedHost ?: _uiState.value.savedPcs.firstOrNull()?.host

    testJob?.cancel()
    _uiState.update {
      it.copy(
        connectionTest =
          ConnectionTestState(
            isRunning = true,
            targetHost = candidateHost,
            wifiStatus = StepStatus.RUNNING,
            pcStatus = StepStatus.IDLE,
            sessionStatus = StepStatus.IDLE,
          )
      )
    }

    testJob =
      viewModelScope.launch {
        val wifiOk = lanProber.hasActiveNetwork()
        _uiState.update { it.copy(hasWifi = wifiOk) }
        if (!wifiOk) {
          _uiState.update {
            it.copy(
              connectionTest =
                ConnectionTestState(
                  isRunning = false,
                  targetHost = candidateHost,
                  wifiStatus = StepStatus.FAILED,
                  pcStatus = StepStatus.IDLE,
                  sessionStatus = StepStatus.IDLE,
                )
            )
          }
          return@launch
        }

        if (candidateHost == null) {
          _uiState.update {
            it.copy(
              connectionTest =
                ConnectionTestState(
                  isRunning = false,
                  targetHost = null,
                  wifiStatus = StepStatus.PASSED,
                  pcStatus = StepStatus.FAILED,
                  sessionStatus = StepStatus.IDLE,
                  needsAddressHint = true,
                )
            )
          }
          return@launch
        }

        _uiState.update {
          it.copy(
            connectionTest =
              it.connectionTest.copy(
                wifiStatus = StepStatus.PASSED,
                pcStatus = StepStatus.RUNNING,
              )
          )
        }

        val pcOk = lanProber.isServerReachable(candidateHost, timeoutMs = 2200L)
        if (!pcOk) {
          _uiState.update {
            it.copy(
              reachability = it.reachability + (candidateHost to false),
              connectionTest =
                ConnectionTestState(
                  isRunning = false,
                  targetHost = candidateHost,
                  wifiStatus = StepStatus.PASSED,
                  pcStatus = StepStatus.FAILED,
                  sessionStatus = StepStatus.IDLE,
                ),
            )
          }
          return@launch
        }

        _uiState.update {
          it.copy(
            reachability = it.reachability + (candidateHost to true),
            connectionTest =
              it.connectionTest.copy(
                pcStatus = StepStatus.PASSED,
                sessionStatus = StepStatus.RUNNING,
              ),
          )
        }

        val cookieHeader = cookieStore.getCookieHeader(candidateHost)
        val sessionRes = lanProber.checkSessionAndMeeting(candidateHost, cookieHeader)
        when (sessionRes) {
          is SessionCheckResult.Valid -> {
            if (sessionRes.meetingLabel.isNotBlank() &&
              _uiState.value.savedPcs.any { it.host == candidateHost }
            ) {
              prefs.updatePcMeetingLabel(candidateHost, sessionRes.meetingLabel)
            }
            _uiState.update {
              it.copy(
                sessionValidity = it.sessionValidity + (candidateHost to true),
                connectionTest =
                  ConnectionTestState(
                    isRunning = false,
                    targetHost = candidateHost,
                    wifiStatus = StepStatus.PASSED,
                    pcStatus = StepStatus.PASSED,
                    sessionStatus = StepStatus.PASSED,
                    sessionValid = true,
                  ),
              )
            }
          }
          SessionCheckResult.Unauthorized -> {
            _uiState.update {
              it.copy(
                sessionValidity = it.sessionValidity + (candidateHost to false),
                connectionTest =
                  ConnectionTestState(
                    isRunning = false,
                    targetHost = candidateHost,
                    wifiStatus = StepStatus.PASSED,
                    pcStatus = StepStatus.PASSED,
                    sessionStatus = StepStatus.FAILED,
                    sessionValid = false,
                  ),
              )
            }
          }
          SessionCheckResult.Unreachable -> {
            _uiState.update {
              it.copy(
                connectionTest =
                  ConnectionTestState(
                    isRunning = false,
                    targetHost = candidateHost,
                    wifiStatus = StepStatus.PASSED,
                    pcStatus = StepStatus.PASSED,
                    sessionStatus = StepStatus.FAILED,
                    sessionValid = null,
                  ),
              )
            }
          }
        }
      }
  }

  fun handleDeepLink(rawUri: String?) {
    val raw = rawUri?.trim().orEmpty()
    if (raw.isEmpty()) return
    if (_uiState.value.route is ShellRoute.LegalGate) {
      pendingLegalDeepLink = raw
      return
    }
    hasHandledDeepLink = true
    // Nunca persistir o token no campo visível; valida e tenta conectar direto, pulando onboarding.
    val resolved = TargetResolver.parseTarget(raw)
    if (resolved == null) {
      _uiState.update {
        it.copy(
          route = ShellRoute.Connect,
          onboardingReady = true,
          isConnecting = false,
          feedback = ConnectFeedback(R.string.err_invalid_target, isError = true),
        )
      }
      return
    }
    _uiState.update { it.copy(route = ShellRoute.Connect, onboardingReady = true) }
    connect(raw)
  }

  fun onQrScanned(rawContent: String) {
    _uiState.update { it.copy(route = ShellRoute.Connect) }
    connect(rawContent)
  }

  fun connect(raw: String = _uiState.value.targetInput) {
    if (_uiState.value.isConnecting) return
    val resolved = TargetResolver.parseTarget(raw)
    if (resolved == null) {
      _uiState.update {
        it.copy(feedback = ConnectFeedback(R.string.err_invalid_target, isError = true))
      }
      return
    }

    discoverJob?.cancel()
    _uiState.update {
      it.copy(
        isConnecting = true,
        isDiscoveringLan = false,
        feedback = ConnectFeedback(R.string.status_probing, isError = false),
      )
    }

    viewModelScope.launch {
      val reachable = lanProber.isServerReachable(resolved.host)
      if (!reachable) {
        val wifiOk = lanProber.hasActiveNetwork()
        val errRes = if (wifiOk) R.string.err_pc_unreachable else R.string.err_no_wifi
        _uiState.update {
          it.copy(
            hasWifi = wifiOk,
            isConnecting = false,
            feedback = ConnectFeedback(errRes, isError = true),
            reachability = it.reachability + (resolved.host to false),
          )
        }
        return@launch
      }

      // Salva apenas o IP privado do PC — nunca o token de pareamento.
      prefs.savePc(resolved.host)
      if (!resolved.isPairing) {
        val cookieHeader = cookieStore.getCookieHeader(resolved.host)
        if (!cookieHeader.isNullOrBlank()) {
          val check = lanProber.checkSessionAndMeeting(resolved.host, cookieHeader)
          if (check is SessionCheckResult.Valid && check.meetingLabel.isNotBlank()) {
            prefs.updatePcMeetingLabel(resolved.host, check.meetingLabel)
          }
        }
      }

      _uiState.update {
        it.copy(
          hasWifi = true,
          isConnecting = false,
          targetInput = resolved.host,
          feedback = null,
          reachability = it.reachability + (resolved.host to true),
          route =
            ShellRoute.RemoteSession(
              url = resolved.fullUrl,
              host = resolved.host,
              isPairing = resolved.isPairing,
            ),
        )
      }
    }
  }

  fun refreshSavedReachability() {
    viewModelScope.launch { probeSavedPcs(prefs.savedPcs.first()) }
  }

  private fun probeSavedPcs(pcs: List<SavedPc>) {
    if (pcs.isEmpty()) return
    viewModelScope.launch {
      _uiState.update { state ->
        val pendingMap = state.reachability.toMutableMap()
        for (pc in pcs) {
          if (!pendingMap.containsKey(pc.host)) pendingMap[pc.host] = null
        }
        state.copy(reachability = pendingMap)
      }
      val results =
        pcs
          .map { pc ->
            async {
              val reachable = lanProber.isServerReachable(pc.host, timeoutMs = 1800L)
              var sessionValid: Boolean? = null
              if (reachable) {
                val cookie = cookieStore.getCookieHeader(pc.host)
                if (!cookie.isNullOrBlank()) {
                  when (val res = lanProber.checkSessionAndMeeting(pc.host, cookie)) {
                    is SessionCheckResult.Valid -> {
                      sessionValid = true
                      if (res.meetingLabel.isNotBlank() && res.meetingLabel != pc.lastMeetingLabel) {
                        prefs.updatePcMeetingLabel(pc.host, res.meetingLabel)
                      }
                    }
                    SessionCheckResult.Unauthorized -> sessionValid = false
                    SessionCheckResult.Unreachable -> sessionValid = null
                  }
                } else {
                  sessionValid = false
                }
              }
              Triple(pc.host, reachable, sessionValid)
            }
          }
          .awaitAll()

      _uiState.update { state ->
        val nextReach = results.associate { it.first to it.second }
        val nextSess = results.associate { it.first to it.third }
        state.copy(
          reachability = state.reachability + nextReach,
          sessionValidity = state.sessionValidity + nextSess,
        )
      }
    }
  }

  class Factory(
    private val prefs: DevicePrefsRepository,
    private val lanProber: LanProber,
    private val cookieStore: SessionCookieStore,
    private val meetingContentClient: MeetingContentClient = MeetingContentApi(),
    private val shortcutSync: ShortcutSync = NoOpShortcutSync,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return MainViewModel(prefs, lanProber, cookieStore, meetingContentClient, shortcutSync) as T
    }
  }
}
