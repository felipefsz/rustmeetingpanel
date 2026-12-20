package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.DeviceStorage
import com.example.network.AndroidSessionCookieStore
import com.example.network.MeetingContentApi
import com.example.network.ServerProbe
import com.example.system.AndroidShortcutSync
import com.example.system.BiometricGate
import com.example.system.LiveTimerService
import com.example.core.canShowUpdateBanner
import com.example.ui.ConnectionScreen
import com.example.ui.update.UpdateBanner
import com.example.ui.update.UpdateSheet
import com.example.update.UpdateController
import com.example.ui.OnboardingScreen
import com.example.ui.QrScannerScreen
import com.example.ui.RemoteWebViewScreen
import com.example.ui.theme.MeetingPanelTheme
import kotlinx.serialization.Serializable

@Serializable private data class OnboardingNavRoute(val reopenedFromHelp: Boolean = false)

@Serializable private data object ConnectNavRoute

@Serializable private data object QrScannerNavRoute

@Serializable
private data class RemoteSessionNavRoute(
  val url: String,
  val host: String,
  val isPairing: Boolean,
)

class MainActivity : FragmentActivity() {

  private val viewModel: MainViewModel by viewModels {
    MainViewModel.Factory(
      prefs = DeviceStorage(applicationContext),
      lanProber = ServerProbe(applicationContext),
      cookieStore = AndroidSessionCookieStore(),
      meetingContentClient = MeetingContentApi(),
      shortcutSync = AndroidShortcutSync(applicationContext),
    )
  }

  private var pendingDeepLinkUri by mutableStateOf<String?>(null)

  private val meetingContentApi = MeetingContentApi()
  private val sessionCookieStore = AndroidSessionCookieStore()

  private val updateController: UpdateController by lazy {
    UpdateController(
      context = applicationContext,
      prefs = DeviceStorage(applicationContext),
      scope = lifecycleScope,
    )
  }

  @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
  override fun onCreate(savedInstanceState: Bundle?) {
    val splashScreen = installSplashScreen()
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    // Check discreto e espaçado; nada baixa sem toque (ver UpdateController).
    updateController.checkIfStale()
    splashScreen.setKeepOnScreenCondition { !viewModel.uiState.value.onboardingReady }

    if (savedInstanceState == null) {
      handleIntent(intent)
    }

    setContent {
      val uiState by viewModel.uiState.collectAsStateWithLifecycle()
      // Tema persistido do aparelho (sincroniza com o /remote web).
      val darkTheme =
        when (uiState.themeChoice) {
          "dark" -> true
          "light" -> false
          else -> isSystemInDarkTheme()
        }
      MeetingPanelTheme(darkTheme = darkTheme) {
        val updateState by updateController.state.collectAsStateWithLifecycle()
        var showUpdateSheet by remember { mutableStateOf(false) }
        val windowSizeClass = calculateWindowSizeClass(this)
        val isTwoPane = windowSizeClass.widthSizeClass != WindowWidthSizeClass.Compact

        // Processa deep links (atalhos ou Quick Tile) respeitando a trava biométrica quando ligada
        LaunchedEffect(uiState.onboardingReady, pendingDeepLinkUri) {
          val uri = pendingDeepLinkUri
          if (uiState.onboardingReady && !uri.isNullOrBlank()) {
            pendingDeepLinkUri = null
            runWithBiometricIfEnabled(R.string.biometric_prompt_title) {
              viewModel.handleDeepLink(uri)
            }
          }
        }

        // Em tablets (layout 2 colunas), carrega pré-reunião automaticamente para o PC online
        LaunchedEffect(isTwoPane, uiState.quickReconnectPc?.host) {
          val quickHost = uiState.quickReconnectPc?.host
          if (isTwoPane && quickHost != null && uiState.preflightState is PreflightUiState.Idle) {
            viewModel.refreshPreflight(quickHost)
          }
        }

        if (!uiState.onboardingReady) {
          Box(
            modifier =
              Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
          )
        } else {
          val navController = rememberNavController()
          val targetNavRoute: Any =
            when (val r = uiState.route) {
              is ShellRoute.Onboarding -> OnboardingNavRoute(reopenedFromHelp = r.reopenedFromHelp)
              ShellRoute.Connect -> ConnectNavRoute
              ShellRoute.QrScanner -> QrScannerNavRoute
              is ShellRoute.RemoteSession ->
                RemoteSessionNavRoute(url = r.url, host = r.host, isPairing = r.isPairing)
            }

          LaunchedEffect(uiState.route) {
            navController.navigate(targetNavRoute) {
              popUpTo(0) { inclusive = true }
              launchSingleTop = true
            }
          }

          NavHost(
            navController = navController,
            startDestination = targetNavRoute,
            modifier = Modifier.fillMaxSize(),
          ) {
            composable<OnboardingNavRoute> { entry ->
              val route = entry.toRoute<OnboardingNavRoute>()
              OnboardingScreen(
                reopenedFromHelp = route.reopenedFromHelp,
                onFinish = viewModel::completeOnboarding,
              )
            }

            composable<ConnectNavRoute> {
              // Raiz: Voltar minimiza em vez de matar (estado preservado).
              BackHandler { moveTaskToBack(true) }
              Box(modifier = Modifier.fillMaxSize()) {
              ConnectionScreen(
                uiState = uiState,
                isTwoPane = isTwoPane,
                onTargetChange = viewModel::onTargetInputChange,
                onScanQrClick = viewModel::openQrScanner,
                onPasteLinkClick = viewModel::pasteFromClipboard,
                onDiscoverLanClick = viewModel::discoverLanPcs,
                onDiscoveredHostClick = viewModel::selectDiscoveredHost,
                onConnectClick = {
                  runWithBiometricIfEnabled(R.string.biometric_prompt_title) {
                    viewModel.connect()
                  }
                },
                onQuickReconnectClick = { host ->
                  runWithBiometricIfEnabled(R.string.biometric_prompt_title) {
                    viewModel.connect(host)
                  }
                },
                onRunConnectionTestClick = viewModel::runConnectionTest,
                onSavedPcClick = { host ->
                  runWithBiometricIfEnabled(R.string.biometric_prompt_title) {
                    viewModel.connect(host)
                  }
                },
                onRenamePc = viewModel::renamePc,
                onUnpairPcClick = { host ->
                  runWithBiometricIfEnabled(R.string.biometric_prompt_unpair_title) {
                    viewModel.unpairPc(host)
                  }
                },
                onToggleShowIp = viewModel::toggleShowIpInSavedList,
                onHelpClick = viewModel::openOnboardingFromHelp,
                onSelectTab = viewModel::selectHomeTab,
                onRefreshPreflightClick = { viewModel.refreshPreflight() },
                onToggleBiometricLock = viewModel::setBiometricLockEnabled,
              )
              if (
                canShowUpdateBanner(
                  meetingActive = false,
                  dismissedIdentity = updateState.dismissedIdentity,
                  offer = updateState.offer,
                )
              ) {
                UpdateBanner(
                  state = updateState,
                  onOpen = { showUpdateSheet = true },
                  onDismiss = updateController::dismissOffer,
                  modifier =
                    Modifier
                      .align(Alignment.BottomCenter)
                      .navigationBarsPadding()
                      .padding(horizontal = 14.dp)
                      .padding(bottom = 12.dp)
                      .widthIn(max = 560.dp),
                )
              }
              }
            }

            composable<QrScannerNavRoute> {
              QrScannerScreen(
                onQrScanned = viewModel::onQrScanned,
                onClose = viewModel::closeQrScanner,
              )
            }

            composable<RemoteSessionNavRoute> { entry ->
              val route = entry.toRoute<RemoteSessionNavRoute>()
              RemoteWebViewScreen(
                targetUrl = route.url,
                host = route.host,
                alias = uiState.aliasOrHost(route.host),
                keepScreenOn = uiState.keepScreenOn,
                liveNotificationEnabled = uiState.liveNotificationEnabled,
                updateState = updateState,
                themeChoice = uiState.themeChoice,
                onSelectTheme = viewModel::setThemeChoice,
                onRefreshInstallPermission = updateController::refreshInstallPermission,
                fetchMeetingActive = {
                  val cookie = sessionCookieStore.getCookieHeader(route.host)
                  meetingContentApi.fetchMeetingActive(route.host, cookie)
                },
                onToggleKeepScreenOn = viewModel::setKeepScreenOn,
                onToggleLiveNotification = viewModel::setLiveNotificationEnabled,
                onSelectUpdateChannel = updateController::setChannel,
                onToggleUpdateWifiOnly = updateController::setWifiOnly,
                onToggleReduceTransparency = updateController::setReduceTransparency,
                onCheckUpdateNow = { updateController.check(force = true) },
                onInstallUpdate = { meetingActive, revalidate ->
                  updateController.downloadAndInstall(meetingActive, revalidate)
                },
                onDismissUpdateBanner = updateController::dismissOffer,
                onChangePc = viewModel::returnToConnect,
                onScanNewQr = viewModel::openQrScanner,
                onExitApp = {
                  LiveTimerService.stop(applicationContext)
                  finish()
                },
              )
            }
          }

          if (showUpdateSheet && updateState.offer != null) {
            UpdateSheet(
              state = updateState,
              meetingActive = false,
              onInstall = { updateController.downloadAndInstall(meetingActive = false) },
              onDismiss = { showUpdateSheet = false },
              onRefreshInstallPermission = updateController::refreshInstallPermission,
            )
          }
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleIntent(intent)
  }

  override fun onDestroy() {
    if (isFinishing) {
      LiveTimerService.stop(applicationContext)
    }
    super.onDestroy()
  }

  private fun handleIntent(intent: Intent?) {
    when (intent?.action) {
      AndroidShortcutSync.ACTION_OPEN_QR_SCANNER -> viewModel.handleOpenQrShortcut()
      Intent.ACTION_VIEW -> {
        val rawUri = intent.dataString
        if (!rawUri.isNullOrBlank()) {
          pendingDeepLinkUri = rawUri
        }
      }
    }
  }

  private fun runWithBiometricIfEnabled(
    titleRes: Int,
    onAuthorized: () -> Unit,
  ) {
    if (!viewModel.uiState.value.biometricLockEnabled) {
      onAuthorized()
      return
    }
    if (!BiometricGate.canAuthenticate(this)) {
      viewModel.showFeedback(R.string.biometric_unavailable_msg, isError = true)
      return
    }
    BiometricGate.authenticate(
      activity = this,
      title = getString(titleRes),
      subtitle = getString(R.string.biometric_prompt_subtitle),
      onSuccess = onAuthorized,
      onFailedOrCancelled = { _ -> },
    )
  }
}
