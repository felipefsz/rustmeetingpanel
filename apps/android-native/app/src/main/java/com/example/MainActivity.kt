package com.example

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.toArgb
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.core.canShowUpdateBanner
import com.example.data.DeviceStorage
import com.example.network.AndroidSessionCookieStore
import com.example.network.MeetingContentApi
import com.example.network.ServerProbe
import com.example.system.AndroidShortcutSync
import com.example.system.BiometricGate
import com.example.system.ShortcutTarget
import com.example.system.LiveTimerService
import com.example.system.SalaoWidgetProvider
import com.example.ui.ConnectionScreen
import com.example.ui.ProvideAppLanguage
import com.example.ui.LegalGateScreen
import com.example.ui.OnboardingScreen
import com.example.ui.QrScannerScreen
import com.example.ui.RemoteNativeScreen
import com.example.ui.remote.MediaPreviewCache
import com.example.ui.remote.buildPreviewRemoteState
import com.example.ui.shell.StatusBarGlassScrim
import com.example.ui.shell.systemNavBottomPadding
import com.example.ui.theme.MeetingPanelTheme
import com.example.ui.theme.PaperDark
import com.example.ui.theme.PaperLight
import com.example.ui.remote.HardwareVolumeKeyHost
import com.example.ui.remote.VolumeCueDirection
import com.example.ui.update.UpdateBanner
import com.example.ui.update.UpdateSheet
import com.example.update.UpdateController

class MainActivity : FragmentActivity(), HardwareVolumeKeyHost {

  // Botões físicos de volume p/ partes (bloco 40, opt-in): handler
  // só existe com opt-in + operar + sem modal; retornar false (sem
  // alvo/modal) devolve a tecla ao volume do aparelho.
  private var volumeKeyHandler: ((VolumeCueDirection) -> Boolean)? = null
  private var consumedVolumeKeyCode: Int? = null

  override fun setVolumeKeyHandler(handler: ((VolumeCueDirection) -> Boolean)?) {
    volumeKeyHandler = handler
    if (handler == null) consumedVolumeKeyCode = null
  }

  override fun dispatchKeyEvent(event: KeyEvent): Boolean {
    val keyCode = event.keyCode
    if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
      val handler = volumeKeyHandler
      if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && handler != null) {
        val direction =
          if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) VolumeCueDirection.NEXT
          else VolumeCueDirection.PREVIOUS
        if (handler(direction)) {
          consumedVolumeKeyCode = keyCode
          return true
        }
        // Sem alvo: não consome — volume do aparelho funciona.
      } else if (event.action == KeyEvent.ACTION_UP && consumedVolumeKeyCode == keyCode) {
        consumedVolumeKeyCode = null
        return true
      } else if (event.action == KeyEvent.ACTION_DOWN && consumedVolumeKeyCode == keyCode) {
        // Segurar não repete o avanço.
        return true
      }
    }
    return super.dispatchKeyEvent(event)
  }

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
  // Atalho do ícone (bloco 39): só abre tela dentro da sessão;
  // pendente expira p/ não pular de tela num conectar tardio.
  private var pendingShortcutTarget by mutableStateOf<ShortcutTarget?>(null)
  private var pendingShortcutAtMs by mutableStateOf(0L)
  // Toque repetido no mesmo atalho renova o prazo: o nonce relança
  // a expiração mesmo com o alvo igual (bloco 39, críticos).
  private var pendingShortcutNonce by mutableStateOf(0)

  // Último tema aplicado às barras do sistema (reaplica no onResume:
  // voltar de outro app/configuração pode restaurar scrim/ícones).
  private var appliedDarkTheme: Boolean? = null
  private var appliedQrOpen: Boolean? = null
  // Leitor QR aberto (fundo câmera escuro): as barras ficam com
  // ícones claros mesmo no tema claro, e NENHUMA reaplicação
  // (tema/onResume/restauração do QR) sobrescreve isso.
  private var qrScannerOpen: Boolean = false
  private var mirroredThemeChoice: String? = null

  /**
   * Barras do sistema transparentes premium (Instagram/YouTube):
   * conteúdo edge-to-edge atrás, SEM o scrim de contraste que o
   * Android punha atrás da nav/status com cor transparente, e
   * ícones escuros no tema claro / claros no escuro — seguindo o
   * tema DO APP, não o do sistema. Fundo da janela acompanha o
   * papel do tema: atrás das barras nunca aparece o fundo de
   * lançamento de outro modo.
   */
  private fun applyPremiumSystemBars(darkTheme: Boolean) {
    appliedDarkTheme = darkTheme
    appliedQrOpen = qrScannerOpen
    val style =
      when {
        // QR: ícones claros sobre a câmera, qualquer tema.
        qrScannerOpen || darkTheme -> SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        // API 24-26: sem windowLightNavigationBar (27+), os ícones
        // da nav são sempre claros — nav transparente no tema claro
        // os sumia. Scrim escuro translúcido atrás da nav resolve.
        Build.VERSION.SDK_INT < 27 ->
          SystemBarStyle.light(
            AndroidColor.TRANSPARENT,
            AndroidColor.argb(102, 0, 0, 0),
          )
        else -> SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
      }
    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    if (Build.VERSION.SDK_INT in 29..34) {
      @Suppress("DEPRECATION")
      window.isStatusBarContrastEnforced = false
      window.isNavigationBarContrastEnforced = false
    }
    if (Build.VERSION.SDK_INT in 28..34) {
      @Suppress("DEPRECATION")
      window.navigationBarDividerColor = AndroidColor.TRANSPARENT
    }
    window.setBackgroundDrawable(
      ColorDrawable(
        if (darkTheme || qrScannerOpen) PaperDark.toArgb() else PaperLight.toArgb()
      )
    )
  }

  private val updateController: UpdateController by lazy {
    UpdateController(
      context = applicationContext,
      prefs = DeviceStorage(applicationContext),
      scope = lifecycleScope,
    )
  }

  override fun onTrimMemory(level: Int) {
    super.onTrimMemory(level)
    // Cache de pôsteres é o primeiro a sair sob pressão de memória.
    MediaPreviewCache.trim(level)
  }

  @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
  override fun onCreate(savedInstanceState: Bundle?) {
    val splashScreen = installSplashScreen()
    super.onCreate(savedInstanceState)
    // 1º frame já no tema PERSISTIDO do app (espelho síncrono;
    // sistema só quando a escolha é "system"/nunca feita) — antes
    // era o modo do sistema e as barras piscavam no modo errado
    // até o DataStore emitir.
    val persistedTheme = DeviceStorage(applicationContext).themeChoiceSync()
    mirroredThemeChoice = persistedTheme.ifBlank { null }
    applyPremiumSystemBars(
      when (persistedTheme) {
        "dark" -> true
        "light" -> false
        else ->
          (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
      }
    )
    preferHighRefreshRate()
    // Check discreto e espaçado (abertura + periódico com o app aberto +
    // retorno em onResume); nada baixa sem toque (ver UpdateController).
    updateController.checkIfStale()
    updateController.startPeriodicChecks()
    // Splash segura até onboarding E idioma persistido (sem flash de idioma).
    splashScreen.setKeepOnScreenCondition {
      val state = viewModel.uiState.value
      !state.onboardingReady || state.languageChoice == null
    }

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
      // Idioma do app aplicado no lugar (sem recreate): contexto
      // localizado recompõe as telas; sessão/estado preservados.
      // Barras do sistema seguem o tema DO APP (não o do sistema):
      // enableEdgeToEdge() padrão usa o modo do sistema e punha
      // gradiente/ícones escuros sobre o modo branco do app.
      // Só quando o tema muda: SideEffect roda a cada recomposição do
      // root (tick de estado/SSE) e enableEdgeToEdge mexe no
      // WindowInsetsController toda vez — trabalho de janela por tick.
      val qrOpen = uiState.route is ShellRoute.QrScanner
      SideEffect {
        qrScannerOpen = qrOpen
        // Backfill do espelho síncrono (instalações antigas) e
        // qualquer troca de tema: próximo onCreate já nasce certo.
        val choice = uiState.themeChoice
        if (choice in setOf("system", "light", "dark") &&
          mirroredThemeChoice != choice
        ) {
          mirroredThemeChoice = choice
          DeviceStorage(applicationContext).mirrorThemeChoice(choice)
        }
        if (appliedDarkTheme != darkTheme || appliedQrOpen != qrOpen) {
          applyPremiumSystemBars(darkTheme)
        }
      }
      ProvideAppLanguage(uiState.languageChoice ?: "system") {
      MeetingPanelTheme(darkTheme = darkTheme) {
        val updateState by updateController.state.collectAsStateWithLifecycle()
        var showUpdateSheet by remember { mutableStateOf(false) }
        // Gate real da sessão (null = sem estado do PC, bloqueia instalar);
        // holder p/ revalidar depois do download com o valor do momento.
        val sessionMeetingActive = remember { mutableStateOf<Boolean?>(false) }
        // Recalcula só quando a configuração muda (rotação/fonte/janela),
        // não a cada recomposição do root.
        val configuration = androidx.compose.ui.platform.LocalConfiguration.current
        // calculateWindowSizeClass é @Composable (não entra em remember);
        // mesmo cálculo a partir da configuração, só quando ela muda.
        val windowSizeClass =
          remember(configuration.screenWidthDp, configuration.screenHeightDp) {
            androidx.compose.material3.windowsizeclass.WindowSizeClass.calculateFromSize(
              androidx.compose.ui.unit.DpSize(
                configuration.screenWidthDp.dp,
                configuration.screenHeightDp.dp,
              )
            )
          }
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

        LaunchedEffect(pendingShortcutNonce) {
          if (pendingShortcutTarget != null) {
            kotlinx.coroutines.delay(120_000)
            if (System.currentTimeMillis() - pendingShortcutAtMs >= 120_000) {
              pendingShortcutTarget = null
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
              Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
          )
        } else {
          // Navegação state-driven: a rota do ViewModel É a tela. Sem NavHost,
          // sem startDestination dinâmico, sem navigate(popUpTo(0) inclusive)
          // a cada troca — era isso que fechava o app ao conectar/parear pelo
          // link (back stack esvaziada + destino inicial trocando sob o
          // NavController). Trocar de rota só troca o ramo do when; sair do
          // ramo descarta o estado local da tela, como antes.
          // Voltar hierárquico: cada tela pode ter BackHandler próprio (o de
          // dentro vence); os daqui são o piso — onboarding-ajuda/remote
          // voltam para Conectar (QR já tem o dele), e na raiz Voltar
          // minimiza sem matar.
          // Véu glass da status bar sobre TODAS as rotas (bloco 36):
          // conteúdo rola atrás da barra transparente e o gradiente
          // curto mantém os ícones legíveis, sem fundo sólido fixo
          // por tela. QR fica fora (câmera escura, ícones claros);
          // preview/vídeo em tela cheia são janela própria (Dialog).
          Box(modifier = Modifier.fillMaxSize()) {
          when (val route = uiState.route) {
            is ShellRoute.LegalGate -> {
              // Sem aceite não avança; Voltar minimiza sem matar.
              BackHandler { moveTaskToBack(true) }
              LegalGateScreen(
                firstRun = route.firstRun,
                onAccept = viewModel::acceptLegalTerms,
              )
            }

            is ShellRoute.Onboarding -> {
              BackHandler {
                if (route.reopenedFromHelp) {
                  viewModel.completeOnboarding()
                } else {
                  moveTaskToBack(true)
                }
              }
              OnboardingScreen(
                reopenedFromHelp = route.reopenedFromHelp,
                onFinish = viewModel::completeOnboarding,
              )
            }

            ShellRoute.Connect -> {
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
                  onToggleBiometricLock = { enabled ->
                    // Ligar E desligar a trava exigem digital/PIN.
                    // Sem credencial no aparelho, desligar é permitido
                    // com aviso (trava sem digital/PIN não protege nada
                    // e prenderia o dono); ligar continua barrado na UI.
                    if (!enabled && !BiometricGate.canAuthenticate(this@MainActivity)) {
                      viewModel.setBiometricLockEnabled(false)
                      viewModel.showFeedback(R.string.biometric_unavailable_msg, isError = true)
                    } else {
                      runWithBiometricAlways(
                        if (enabled) R.string.biometric_prompt_enable_title
                        else R.string.biometric_prompt_disable_title,
                      ) { viewModel.setBiometricLockEnabled(enabled) }
                    }
                  },
                  languageChoice = uiState.languageChoice ?: "system",
                  onSelectLanguage = viewModel::setLanguageChoice,
                  onPreviewClick = viewModel::openPreviewSession,
                  updateState = updateState,
                  onSelectUpdateChannel = updateController::setChannel,
                  onToggleUpdateWifiOnly = updateController::setWifiOnly,
                  onCheckUpdateNow = { updateController.check(force = true) },
                  onOpenUpdateOffer = { showUpdateSheet = true },
                  onRefreshInstallPermission = updateController::refreshInstallPermission,
                )
                // Atalho pendente: avisa na conexão que, ao conectar,
                // abre a tela do atalho (bloco 39, críticos) — nada
                // de pular de tela sem explicação minutos depois.
                val pendingShortcut = pendingShortcutTarget
                if (pendingShortcut != null) {
                  Surface(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier =
                      Modifier.align(Alignment.TopCenter)
                        .padding(horizontal = 14.dp)
                        .padding(top = 56.dp)
                        .widthIn(max = 560.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                  ) {
                    Text(
                      text =
                        androidx.compose.ui.res.stringResource(
                          R.string.shortcut_pending_notice,
                          androidx.compose.ui.res.stringResource(
                            when (pendingShortcut) {
                              ShortcutTarget.PARTS -> R.string.shortcut_target_parts
                              ShortcutTarget.TIMER -> R.string.shortcut_target_timer
                              ShortcutTarget.HISTORY -> R.string.shortcut_target_history
                              ShortcutTarget.SEARCH -> R.string.shortcut_target_search
                            }
                          ),
                        ),
                      style = MaterialTheme.typography.bodyMedium,
                      modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                  }
                }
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
                      Modifier.align(Alignment.BottomCenter)
                        .padding(horizontal = 14.dp)
                        .padding(bottom = systemNavBottomPadding(minGap = 12.dp))
                        .widthIn(max = 560.dp),
                  )
                }
              }
            }

            ShellRoute.QrScanner -> {
              // QrScannerScreen já tem BackHandler(onClose) próprio.
              QrScannerScreen(
                onQrScanned = viewModel::onQrScanned,
                onClose = viewModel::closeQrScanner,
                onOpenChanged = { open ->
                  qrScannerOpen = open
                  // Restauração passa pelo tema ATUAL (nunca pelo
                  // valor velho guardado ao abrir o leitor).
                  appliedDarkTheme?.let { applyPremiumSystemBars(it) }
                },
              )
            }

            is ShellRoute.RemoteSession -> {
              // Piso hierárquico: se a tela nativa não consumir o Voltar
              // (aba/sheet internos vencem por estarem dentro), volta p/ Conectar.
              BackHandler { viewModel.returnToConnect() }
              // key(url): parear/trocar de PC recria a sessão do zero;
              // recompor com a mesma URL preserva o estado da tela.
              key(route.url) {
                RemoteNativeScreen(
                  targetUrl = route.url,
                  host = route.host,
                  isPairing = route.isPairing,
                  onChangePc = viewModel::returnToConnect,
                  onScanNewQr = viewModel::openQrScanner,
                  themeChoice = uiState.themeChoice,
                  onSelectTheme = viewModel::setThemeChoice,
                  languageChoice = uiState.languageChoice ?: "system",
                  onSelectLanguage = viewModel::setLanguageChoice,
                  updateState = updateState,
                  onOpenUpdateOffer = { showUpdateSheet = true },
                  onDismissUpdateOffer = updateController::dismissOffer,
                  onSelectUpdateChannel = updateController::setChannel,
                  onToggleUpdateWifiOnly = updateController::setWifiOnly,
                  onCheckUpdateNow = { updateController.check(force = true) },
                  onRefreshInstallPermission = updateController::refreshInstallPermission,
                  onMeetingActiveChange = { sessionMeetingActive.value = it },
                  shortcutTarget = pendingShortcutTarget,
                  shortcutPendingSinceMs = pendingShortcutAtMs,
                  onConsumeShortcutTarget = { pendingShortcutTarget = null },
                )
              }
            }

            ShellRoute.PreviewSession -> {
              BackHandler { viewModel.returnToConnect() }
              val previewLang = uiState.languageChoice ?: "system"
              val isEnglish =
                previewLang == "en" ||
                  (previewLang == "system" &&
                    resources.configuration.locales.get(0).language.startsWith("en"))
              val previewState = remember(isEnglish) { buildPreviewRemoteState(isEnglish) }
              key(isEnglish) {
                RemoteNativeScreen(
                  targetUrl = "",
                  host = getString(R.string.preview_host_label),
                  isPairing = false,
                  onChangePc = viewModel::returnToConnect,
                  onScanNewQr = viewModel::openQrScanner,
                  previewState = previewState,
                  themeChoice = uiState.themeChoice,
                  onSelectTheme = viewModel::setThemeChoice,
                  languageChoice = previewLang,
                  onSelectLanguage = viewModel::setLanguageChoice,
                  updateState = updateState,
                  onOpenUpdateOffer = { showUpdateSheet = true },
                  onDismissUpdateOffer = updateController::dismissOffer,
                  onSelectUpdateChannel = updateController::setChannel,
                  onToggleUpdateWifiOnly = updateController::setWifiOnly,
                  onCheckUpdateNow = { updateController.check(force = true) },
                  onRefreshInstallPermission = updateController::refreshInstallPermission,
                  onMeetingActiveChange = { sessionMeetingActive.value = it },
                )
              }
            }
          }

          if (uiState.route !is ShellRoute.QrScanner) {
            StatusBarGlassScrim(
              Modifier.align(Alignment.TopCenter).zIndex(10f)
            )
          }
          }

          if (showUpdateSheet && updateState.offer != null) {
            val inRemoteSession =
              uiState.route is ShellRoute.RemoteSession ||
                uiState.route is ShellRoute.PreviewSession
            UpdateSheet(
              state = updateState,
              meetingActive = if (inRemoteSession) sessionMeetingActive.value else false,
              onInstall = {
                updateController.downloadAndInstall(
                  meetingActive = if (inRemoteSession) sessionMeetingActive.value else false,
                  revalidateMeetingActive = {
                    // Revalida pela rede no momento de instalar (bloco
                    // 37): o booleano em memória pode congelar se o
                    // SSE cair durante o download. Erro = null =
                    // fail-closed no UpdateController.
                    when (val activeRoute = viewModel.uiState.value.route) {
                      is ShellRoute.RemoteSession -> {
                        val cookie =
                          AndroidSessionCookieStore().getCookieHeader(activeRoute.host)
                        MeetingContentApi().fetchMeetingActive(activeRoute.host, cookie)
                      }
                      ShellRoute.PreviewSession -> sessionMeetingActive.value
                      else -> false
                    }
                  },
                )
              },
              onDismiss = { showUpdateSheet = false },
              onRefreshInstallPermission = updateController::refreshInstallPermission,
            )
          }
        }
      }
      }
    }
  }

  /**
   * Pede a maior taxa do painel (até 120 Hz) na mesma resolução: sem o
   * hint, telas adaptativas (Samsung etc.) podem segurar o app em 60 Hz
   * mesmo com o aparelho em 120 Hz. É só preferência — o sistema ainda
   * pode baixar por bateria/economia; aparelho 60 Hz não muda nada.
   */
  private fun preferHighRefreshRate() {
    if (android.os.Build.VERSION.SDK_INT < 30) return
    val display = display ?: return
    val current = display.mode
    val best =
      display.supportedModes
        .filter {
          it.physicalWidth == current.physicalWidth &&
            it.physicalHeight == current.physicalHeight
        }
        .maxByOrNull { it.refreshRate }
        ?: return
    // Sem early-return por modo atual: reaplicar no onResume precisa
    // reassentar o hint mesmo se o sistema já voltou p/ 120 Hz.
    if (best.refreshRate <= 61f) return
    val attrs = window.attributes
    attrs.preferredRefreshRate = best.refreshRate.coerceAtMost(120f)
    window.attributes = attrs
  }

  override fun onResume() {
    super.onResume()
    appliedDarkTheme?.let { applyPremiumSystemBars(it) }
    // O sistema pode derrubar o hint de refresh ao voltar de
    // segundo plano/economia: reaplica a cada retorno.
    preferHighRefreshRate()
    // Voltou depois de horas/dias: verifica se a cadência venceu e
    // reconfere a permissão de instalar (pode ter mudado nas configurações).
    updateController.checkIfStale()
    updateController.refreshInstallPermission()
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
    // Widget (bloco 40): só abre Partes/Temporizador pelo mesmo
    // pendente dos atalhos do ícone; o deep link do host segue
    // abaixo p/ conectar. Nenhuma ação da reunião dispara aqui.
    when (intent?.getStringExtra(SalaoWidgetProvider.EXTRA_WIDGET_TARGET)) {
      SalaoWidgetProvider.TARGET_PARTS -> {
        pendingShortcutTarget = ShortcutTarget.PARTS
        pendingShortcutAtMs = System.currentTimeMillis()
        pendingShortcutNonce++
        intent.removeExtra(SalaoWidgetProvider.EXTRA_WIDGET_TARGET)
      }
      SalaoWidgetProvider.TARGET_TIMER -> {
        pendingShortcutTarget = ShortcutTarget.TIMER
        pendingShortcutAtMs = System.currentTimeMillis()
        pendingShortcutNonce++
        intent.removeExtra(SalaoWidgetProvider.EXTRA_WIDGET_TARGET)
      }
    }
    val shortcutTarget = AndroidShortcutSync.resolveShortcutTarget(intent?.action)
    if (shortcutTarget != null) {
      // Só navegação: guarda o alvo e a sessão abre a tela quando
      // houver estado do PC. Nenhuma ação da reunião dispara aqui.
      pendingShortcutTarget = shortcutTarget
      pendingShortcutAtMs = System.currentTimeMillis()
      pendingShortcutNonce++
      return
    }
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

  private fun runWithBiometricAlways(titleRes: Int, onAuthorized: () -> Unit) {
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
