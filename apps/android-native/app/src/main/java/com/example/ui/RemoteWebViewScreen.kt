package com.example.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.R
import com.example.core.BackAction
import com.example.core.MediaLowerSegment
import com.example.core.ShellTab
import com.example.core.UpdateChannel
import com.example.core.backActionFor
import com.example.core.canShowUpdateBanner
import com.example.core.webViewNameFor
import com.example.network.TargetResolver
import com.example.system.LiveTimerService
import com.example.ui.shell.FloatingGlassBar
import com.example.ui.shell.consumeTouches
import com.example.ui.shell.MediaLowerSegmented
import com.example.ui.shell.MoreScreen
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.PanelMotion
import com.example.ui.update.UpdateBanner
import com.example.ui.update.UpdateSheet
import com.example.update.UpdateUiState
import kotlinx.coroutines.delay

/**
 * Shell nativo (fase 2) sobre o WebView do `/remote`:
 * - Barra flutuante glass com 4 destinos dirige as abas web existentes
 *   (home/parts/media/more) SEM recarregar: um único WebView vivo atrás,
 *   estado/scroll/SSE preservados por aba; a tabbar web é escondida.
 * - Aba Mais é nativa (aparelho, atualização, trocar PC); Mídias/Lower tem
 *   segmento Mídias|Lower. Fase 3 troca o conteúdo por telas nativas.
 * - Voltar hierárquico (Mais→aba anterior, aba→Início, web, raiz minimiza
 *   sem matar — sair e voltar não recarrega), predictive back do sistema.
 * - Teclado aberto esconde a barra (imePadding nas telas nativas; o campo
 *   web sobe com adjustResize).
 * - Cookie persistente com flush, SSE resiliente, guarda estrita de
 *   navegação, sem @JavascriptInterface (comportamento anterior intacto).
 */
@Composable
fun RemoteWebViewScreen(
  targetUrl: String,
  host: String,
  alias: String = host,
  keepScreenOn: Boolean,
  liveNotificationEnabled: Boolean = false,
  updateState: UpdateUiState = UpdateUiState(),
  themeChoice: String = "",
  onSelectTheme: (String) -> Unit = {},
  onRefreshInstallPermission: () -> Unit = {},
  fetchMeetingActive: suspend () -> Boolean? = { false },
  onToggleKeepScreenOn: (Boolean) -> Unit,
  onToggleLiveNotification: (Boolean) -> Unit = {},
  onSelectUpdateChannel: (UpdateChannel) -> Unit = {},
  onToggleUpdateWifiOnly: (Boolean) -> Unit = {},
  onToggleReduceTransparency: (Boolean) -> Unit = {},
  onCheckUpdateNow: () -> Unit = {},
  onInstallUpdate: (Boolean?, suspend () -> Boolean?) -> Unit = { _, _ -> },
  onDismissUpdateBanner: () -> Unit = {},
  onChangePc: () -> Unit,
  onScanNewQr: () -> Unit,
  onExitApp: () -> Unit,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val haptics = LocalHapticFeedback.current
  val ext = LocalMeetingPanelColors.current
  val density = LocalDensity.current

  var isLoading by remember { mutableStateOf(true) }
  var unreachable by remember { mutableStateOf(false) }
  var sessionExpired by remember { mutableStateOf(false) }
  var blockedBanner by remember { mutableStateOf<String?>(null) }
  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var hasEnteredRemote by remember(targetUrl) { mutableStateOf(!targetUrl.contains("/pair")) }
  var selectedTab by rememberSaveable { mutableStateOf(ShellTab.HOME) }
  var mediaSegment by rememberSaveable { mutableStateOf(MediaLowerSegment.MEDIA) }
  var tabBeforeMore by rememberSaveable { mutableStateOf(ShellTab.HOME) }
  var showUpdateSheet by rememberSaveable { mutableStateOf(false) }
  var meetingActive by remember { mutableStateOf<Boolean?>(null) }
  var pageReadyCounter by remember { mutableStateOf(0) }
  // Graça pós-toque: o sync web→nativo não desfaz a escolha manual recente.
  var lastManualActionMs by remember { mutableLongStateOf(0L) }

  val imeVisible = WindowInsets.ime.getBottom(density) > 0

  val notificationPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      onToggleLiveNotification(granted)
    }

  val hasNotificationPermission: () -> Boolean = {
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
  }

  val toggleLiveNotification: (Boolean) -> Unit = { enabled ->
    if (enabled &&
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      !hasNotificationPermission()
    ) {
      notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    } else {
      onToggleLiveNotification(enabled)
    }
  }

  fun selectTab(tab: ShellTab) {
    lastManualActionMs = System.currentTimeMillis()
    if (tab == ShellTab.MORE && selectedTab != ShellTab.MORE) {
      tabBeforeMore = selectedTab
    }
    selectedTab = tab
    val webName = webViewNameFor(tab, mediaSegment)
    if (webName != null) {
      webViewRef?.let { applyShellToWebView(it, webName) }
    }
  }

  // Estado da reunião p/ gate de update/banner (null = não confirmado).
  // Só com a tela em primeiro plano (RESUMED): fundo não gasta rede/bateria.
  LaunchedEffect(host, hasEnteredRemote) {
    if (!hasEnteredRemote) {
      meetingActive = false
      return@LaunchedEffect
    }
    lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
      while (true) {
        meetingActive = fetchMeetingActive()
        delay(15_000L)
      }
    }
  }

  // Wake Lock opt-in somente durante a operação no controle remoto
  DisposableEffect(keepScreenOn) {
    val window = (context as? Activity)?.window
    if (keepScreenOn) {
      window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    } else {
      window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    onDispose {
      window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
  }

  // Serviço de notificação persistente ativo SOMENTE durante esta sessão aberta
  LaunchedEffect(liveNotificationEnabled, host, alias, sessionExpired, hasEnteredRemote) {
    if (liveNotificationEnabled && !sessionExpired && hasEnteredRemote && hasNotificationPermission()) {
      LiveTimerService.start(context, host, alias)
    } else {
      LiveTimerService.stop(context)
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      LiveTimerService.stop(context)
    }
  }

  // Persistência imediata de cookies + recuperação de SSE no retorno de tela apagada
  DisposableEffect(lifecycleOwner, webViewRef) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> {
          webViewRef?.let { wv ->
            wv.onResume()
            wv.resumeTimers()
            triggerRemoteSseRecovery(wv)
          }
        }
        Lifecycle.Event.ON_PAUSE,
        Lifecycle.Event.ON_STOP -> {
          CookieManager.getInstance().flush()
        }
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)

    val screenReceiver =
      object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
          if (intent?.action == Intent.ACTION_SCREEN_ON ||
            intent?.action == Intent.ACTION_USER_PRESENT
          ) {
            webViewRef?.let { triggerRemoteSseRecovery(it) }
          }
        }
      }
    val filter =
      IntentFilter().apply {
        addAction(Intent.ACTION_SCREEN_ON)
        addAction(Intent.ACTION_USER_PRESENT)
      }
    ContextCompat.registerReceiver(
      context,
      screenReceiver,
      filter,
      ContextCompat.RECEIVER_NOT_EXPORTED,
    )

    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      runCatching { context.unregisterReceiver(screenReceiver) }
      CookieManager.getInstance().flush()
    }
  }

  // Carrega nova URL quando o alvo muda (ex.: novo deep link / QR)
  LaunchedEffect(targetUrl, webViewRef) {
    val wv = webViewRef ?: return@LaunchedEffect
    if (TargetResolver.isWebViewNavigationAllowed(targetUrl, host) && wv.url != targetUrl) {
      unreachable = false
      sessionExpired = false
      blockedBanner = null
      isLoading = true
      wv.loadUrl(targetUrl)
    }
  }

  // Valores atuais p/ o poll de sincronização (efeito de vida longa não
  // pode capturar aba/segmento/tema velhos da primeira composição).
  val currentSelectedTab by rememberUpdatedState(selectedTab)
  val currentMediaSegment by rememberUpdatedState(mediaSegment)
  val currentThemeChoice by rememberUpdatedState(themeChoice)
  val currentOnSelectTheme by rememberUpdatedState(onSelectTheme)

  // Sincroniza aba nativa quando o próprio /remote troca de view
  // (ex.: dock "ir para mídia") e o tema escolhido no web, sem recarregar.
  // Só RESUMED e com graça após toque manual (o clique web é assíncrono;
  // ler a aba velha não pode desfazer a escolha do usuário).
  LaunchedEffect(webViewRef, hasEnteredRemote) {
    val wv = webViewRef ?: return@LaunchedEffect
    if (!hasEnteredRemote) return@LaunchedEffect
    lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
      while (true) {
        delay(3_000L)
        if (System.currentTimeMillis() - lastManualActionMs < MANUAL_GRACE_MS) continue
        wv.evaluateJavascript(
          "(function(){var t=document.querySelector('#tabbar button[aria-current=\"page\"]');" +
            "return (t?t.getAttribute('data-tab'):'')+'|'+(document.documentElement.dataset.themeChoice||'');})()",
        ) { raw ->
          if (System.currentTimeMillis() - lastManualActionMs < MANUAL_GRACE_MS) return@evaluateJavascript
          val parts = raw?.trim('"').orEmpty().split('|')
          val webName = parts.getOrNull(0).orEmpty()
          val webTheme = parts.getOrNull(1).orEmpty()
          // Tema: web mudou (ou 1ª sincronização sem escolha nativa) → adota.
          if (webTheme in setOf("system", "light", "dark") && webTheme != currentThemeChoice) {
            currentOnSelectTheme(webTheme)
          }
          if (currentSelectedTab == ShellTab.MORE) return@evaluateJavascript
          val expected = webViewNameFor(currentSelectedTab, currentMediaSegment)
          if (webName.isNotBlank() && webName != expected) {
            when (webName) {
              "home" -> selectedTab = ShellTab.HOME
              "parts" -> selectedTab = ShellTab.PARTS
              "media" -> {
                selectedTab = ShellTab.MEDIA_LOWER
                mediaSegment = MediaLowerSegment.MEDIA
              }
              "more" -> {
                selectedTab = ShellTab.MEDIA_LOWER
                mediaSegment = MediaLowerSegment.LOWER
              }
            }
          }
        }
      }
    }
  }

  // Tema nativo → web (mesma chave do mobile-kit), sem recarregar.
  LaunchedEffect(themeChoice, webViewRef, hasEnteredRemote, pageReadyCounter) {
    val wv = webViewRef ?: return@LaunchedEffect
    if (!hasEnteredRemote || themeChoice.isBlank()) return@LaunchedEffect
    lastManualActionMs = System.currentTimeMillis()
    applyThemeToWebView(wv, themeChoice)
  }

  // Padding inferior do web sob a pílula nativa (+segmento/banner):
  // último conteúdo sempre alcançável rolando, dock/toast acima da barra.
  val bannerVisible =
    canShowUpdateBanner(meetingActive, updateState.dismissedIdentity, updateState.offer)
  val shellStackPx =
    88 + (if (selectedTab == ShellTab.MEDIA_LOWER) 58 else 0) + (if (bannerVisible) 76 else 0)
  LaunchedEffect(webViewRef, hasEnteredRemote, shellStackPx, pageReadyCounter) {
    val wv = webViewRef ?: return@LaunchedEffect
    if (hasEnteredRemote) applyShellPaddingToWebView(wv, shellStackPx)
  }

  // Voltar hierárquico; na raiz minimiza (estado e SSE preservados).
  BackHandler {
    when (backActionFor(selectedTab, webViewRef?.canGoBack() == true && !unreachable && !sessionExpired)) {
      BackAction.CLOSE_MORE -> selectTab(tabBeforeMore)
      BackAction.GO_HOME -> selectTab(ShellTab.HOME)
      BackAction.WEB_BACK -> webViewRef?.goBack()
      BackAction.MINIMIZE -> (context as? Activity)?.moveTaskToBack(true)
    }
  }

  Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    Column(modifier = Modifier.fillMaxSize()) {
      // Barra superior fina da casca: marca (réguas das seções) + PC + estado
      Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column {
          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
              listOf(ext.treasures, ext.ministry, ext.wine).forEach { color ->
                Box(
                  modifier =
                    Modifier
                      .width(14.dp)
                      .height(4.dp)
                      .clip(CircleShape)
                      .background(color)
                )
              }
            }
            Text(
              text = alias.ifBlank { "$host:${TargetResolver.SERVER_PORT}" },
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f).semantics { heading() },
            )
            Box(
              modifier =
                Modifier
                  .size(8.dp)
                  .clip(CircleShape)
                  .background(if (unreachable) ext.wine else ext.online)
            )
            Text(
              text =
                stringResource(
                  if (unreachable) R.string.more_pc_offline_short else R.string.more_pc_online_short
                ),
              style = MaterialTheme.typography.bodyMedium,
              color = ext.muted,
            )
          }
          if (isLoading && !unreachable) {
            LinearProgressIndicator(
              modifier = Modifier.fillMaxWidth().height(2.dp),
              color = ext.tealAccent,
              trackColor = ext.hairline,
            )
          } else {
            HorizontalDivider(color = ext.hairline)
          }
        }
      }

      blockedBanner?.let { warning ->
        Surface(
          color = ext.wine,
          modifier =
            Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = warning,
              color = androidx.compose.ui.graphics.Color.White,
              style = MaterialTheme.typography.bodyMedium,
              modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { blockedBanner = null }) {
              Text("OK", color = androidx.compose.ui.graphics.Color.White)
            }
          }
        }
      }

      // WebView único e vivo atrás de tudo (inclusive da aba Mais nativa).
      Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        AndroidView(
          modifier = Modifier.fillMaxSize().testTag("remote_webview"),
          factory = { ctx ->
            createHardenedRemoteWebView(
              context = ctx,
              expectedHost = host,
              onLoadingChanged = { loading -> isLoading = loading },
              onEnteredRemote = { hasEnteredRemote = true },
              onPageReady = { wv ->
                pageReadyCounter++
                webViewNameFor(selectedTab, mediaSegment)?.let { applyShellToWebView(wv, it) }
              },
              onMainFrameError = {
                unreachable = true
                isLoading = false
              },
              onSessionUnauthorized = {
                sessionExpired = true
                isLoading = false
                LiveTimerService.stop(ctx)
              },
              onBlockedNavigation = {
                blockedBanner = ctx.getString(R.string.remote_blocked_nav)
              },
            ).also { wv ->
              webViewRef = wv
              if (TargetResolver.isWebViewNavigationAllowed(targetUrl, host)) {
                wv.loadUrl(targetUrl)
              }
            }
          },
          onRelease = { wv ->
            CookieManager.getInstance().flush()
            wv.stopLoading()
            wv.destroy()
            if (webViewRef === wv) webViewRef = null
          },
        )

        if (unreachable || sessionExpired) {
          UnreachableOverlay(
            host = host,
            sessionExpired = sessionExpired,
            onRetry = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              unreachable = false
              sessionExpired = false
              isLoading = true
              webViewRef?.loadUrl(targetUrl)
            },
            onScanNewQr = {
              LiveTimerService.stop(context)
              onScanNewQr()
            },
            onChangePc = {
              LiveTimerService.stop(context)
              onChangePc()
            },
          )
        }

        // Aba Mais nativa sobre o WebView (que segue vivo atrás).
        // Qualificado: dentro do Box, o ColumnScope externo faria o
        // compilador escolher a sobrecarga ColumnScope (DSL_SCOPE_VIOLATION).
        androidx.compose.animation.AnimatedVisibility(
          visible = selectedTab == ShellTab.MORE,
          enter = fadeIn(animationSpec = tween(PanelMotion.STANDARD_MS, easing = PanelMotion.ease)),
          exit = fadeOut(animationSpec = tween(PanelMotion.DIALOG_EXIT_MS, easing = PanelMotion.easeExit)),
        ) {
          MoreScreen(
            alias = alias,
            host = host,
            online = !unreachable,
            keepScreenOn = keepScreenOn,
            liveNotificationEnabled = liveNotificationEnabled && hasNotificationPermission(),
            updateState = updateState,
            themeChoice = themeChoice.ifBlank { "system" },
            onSelectTheme = onSelectTheme,
            onRefreshInstallPermission = onRefreshInstallPermission,
            onToggleKeepScreenOn = onToggleKeepScreenOn,
            onToggleLiveNotification = toggleLiveNotification,
            onSelectChannel = onSelectUpdateChannel,
            onToggleWifiOnly = onToggleUpdateWifiOnly,
            onToggleReduceTransparency = onToggleReduceTransparency,
            onCheckUpdateNow = onCheckUpdateNow,
            onOpenUpdateOffer = { showUpdateSheet = true },
            onChangePc = {
              LiveTimerService.stop(context)
              onChangePc()
            },
            onExitApp = {
              LiveTimerService.stop(context)
              onExitApp()
            },
          )
        }
      }
    }

    // Camada flutuante: banner discreto + segmento + barra glass.
    // Some com o teclado aberto; volta animada (240ms do painel, sem bounce).
    AnimatedVisibility(
      visible = !imeVisible && hasEnteredRemote,
      enter = fadeIn(animationSpec = tween(PanelMotion.STANDARD_MS, easing = PanelMotion.ease)) + slideInVertically(animationSpec = tween(PanelMotion.STANDARD_MS, easing = PanelMotion.ease)) { it / 2 },
      exit = fadeOut(animationSpec = tween(PanelMotion.DIALOG_EXIT_MS, easing = PanelMotion.easeExit)) + slideOutVertically(animationSpec = tween(PanelMotion.DIALOG_EXIT_MS, easing = PanelMotion.easeExit)) { it / 2 },
      modifier = Modifier.align(Alignment.BottomCenter),
    ) {
      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp)
            .padding(bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (canShowUpdateBanner(meetingActive, updateState.dismissedIdentity, updateState.offer)) {
          UpdateBanner(
            state = updateState,
            onOpen = { showUpdateSheet = true },
            onDismiss = onDismissUpdateBanner,
            modifier = Modifier.widthIn(max = 560.dp),
          )
        }
        if (selectedTab == ShellTab.MEDIA_LOWER) {
          MediaLowerSegmented(
            selected = mediaSegment,
            reduceTransparency = updateState.reduceTransparency,
            onSelect = { segment ->
              lastManualActionMs = System.currentTimeMillis()
              mediaSegment = segment
              webViewRef?.let { wv ->
                webViewNameFor(ShellTab.MEDIA_LOWER, segment)?.let { applyShellToWebView(wv, it) }
              }
            },
          )
        }
        FloatingGlassBar(
          selected = selectedTab,
          reduceTransparency = updateState.reduceTransparency,
          updateAvailable = updateState.offer != null,
          onSelect = { tab -> selectTab(tab) },
          modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
        )
      }
    }
  }

  if (showUpdateSheet && updateState.offer != null) {
    UpdateSheet(
      state = updateState,
      meetingActive = meetingActive,
      onInstall = { onInstallUpdate(meetingActive, fetchMeetingActive) },
      onDismiss = { showUpdateSheet = false },
      onRefreshInstallPermission = onRefreshInstallPermission,
    )
  }
}

/**
 * Esconde a tabbar web (a nativa assume) e mostra a view pedida clicando no
 * botão real do /remote — mesmo caminho do toque, com scroll por aba e
 * estado preservados pelo mobile-kit. Sem JavascriptInterface.
 */
private fun applyShellToWebView(webView: WebView, webViewName: String) {
  val url = webView.url ?: return
  if (!url.contains("/remote")) return
  webView.evaluateJavascript(
    """
    (function() {
      try {
        var bar = document.getElementById('tabbar');
        if (bar) { bar.style.display = 'none'; }
        var btn = document.querySelector('#tabbar button[data-tab="$webViewName"]');
        if (btn && btn.getAttribute('aria-current') !== 'page') { btn.click(); }
      } catch (_) {}
    })();
    """.trimIndent(),
    null,
  )
}

/** Graça do sync web→nativo após toque manual (clique web é assíncrono). */
private const val MANUAL_GRACE_MS = 4_000L

/**
 * Padding inferior do /remote sob a camada nativa (pílula 64+12, segmento,
 * banner): injeta/atualiza um <style> próprio; dock (thumbbar) e toast web
 * sobem acima da pílula. Só <768px (tablet usa rail lateral no web).
 */
private fun applyShellPaddingToWebView(webView: WebView, stackPx: Int) {
  val url = webView.url ?: return
  if (!url.contains("/remote")) return
  webView.evaluateJavascript(
    """
    (function() {
      try {
        var id = 'mp-native-shell-style';
        var el = document.getElementById(id);
        if (!el) { el = document.createElement('style'); el.id = id; document.head.appendChild(el); }
        el.textContent =
          '@media (max-width:767px){' +
          'body{padding-bottom:calc(${stackPx}px + env(safe-area-inset-bottom)) !important}' +
          '.thumbbar{bottom:calc(${stackPx + 8}px + env(safe-area-inset-bottom)) !important}' +
          '.toast{bottom:calc(${stackPx + 12}px + env(safe-area-inset-bottom)) !important}' +
          '}';
      } catch (_) {}
    })();
    """.trimIndent(),
    null,
  )
}

/** Tema nativo → /remote: mesma chave/vocabulário do mobile-kit.js. */
private fun applyThemeToWebView(webView: WebView, choice: String) {
  if (choice !in setOf("system", "light", "dark")) return
  val url = webView.url ?: return
  if (!url.contains("/remote")) return
  webView.evaluateJavascript(
    """
    (function() {
      try {
        var c = '$choice';
        var btn = document.querySelector('[data-theme-choice="' + c + '"]');
        if (btn) { btn.click(); return; }
        try { localStorage.setItem('mp-device-theme', c); } catch (_) {}
        var root = document.documentElement;
        if (c === 'system') { delete root.dataset.theme; } else { root.dataset.theme = c; }
        root.dataset.themeChoice = c;
      } catch (_) {}
    })();
    """.trimIndent(),
    null,
  )
}

@Composable
private fun UnreachableOverlay(
  host: String,
  sessionExpired: Boolean,
  onRetry: () -> Unit,
  onScanNewQr: () -> Unit,
  onChangePc: () -> Unit,
) {
  val ext = LocalMeetingPanelColors.current
  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .consumeTouches()
        .background(MaterialTheme.colorScheme.background)
        .padding(24.dp),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth(),
      shape = MaterialTheme.shapes.medium,
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, ext.hairline),
      shadowElevation = 2.dp,
    ) {
      Column(
        modifier = Modifier.padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.LinkOff,
          contentDescription = null,
          tint = ext.wine,
          modifier = Modifier.size(32.dp),
        )
        Text(
          text =
            if (sessionExpired) {
              stringResource(R.string.remote_session_expired_title)
            } else {
              stringResource(R.string.remote_unreachable_title, "$host:${TargetResolver.SERVER_PORT}")
            },
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.semantics { heading() },
        )
        Text(
          text =
            if (sessionExpired) {
              stringResource(R.string.remote_session_expired_body)
            } else {
              stringResource(R.string.remote_unreachable_body)
            },
          style = MaterialTheme.typography.bodyMedium,
          color = ext.muted,
        )
        Button(
          onClick = if (sessionExpired) onScanNewQr else onRetry,
          modifier =
            Modifier
              .fillMaxWidth()
              .height(52.dp)
              .minimumInteractiveComponentSize()
              .testTag("unreachable_primary_button"),
          shape = MaterialTheme.shapes.small,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.primary,
              contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
        ) {
          Icon(
            imageVector = if (sessionExpired) Icons.Rounded.QrCodeScanner else Icons.Rounded.Refresh,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text =
              stringResource(if (sessionExpired) R.string.remote_scan_new else R.string.remote_retry),
            fontWeight = FontWeight.Bold,
          )
        }
        if (!sessionExpired) {
          OutlinedButton(
            onClick = onScanNewQr,
            modifier =
              Modifier
                .fillMaxWidth()
                .height(48.dp)
                .minimumInteractiveComponentSize()
                .testTag("unreachable_scan_button"),
            shape = MaterialTheme.shapes.small,
          ) {
            Text(stringResource(R.string.remote_scan_new))
          }
        }
        TextButton(
          onClick = onChangePc,
          modifier =
            Modifier
              .fillMaxWidth()
              .minimumInteractiveComponentSize()
              .testTag("unreachable_change_pc_button"),
        ) {
          Text(stringResource(R.string.remote_change_pc))
        }
      }
    }
  }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createHardenedRemoteWebView(
  context: Context,
  expectedHost: String,
  onLoadingChanged: (Boolean) -> Unit,
  onEnteredRemote: () -> Unit,
  onPageReady: (WebView) -> Unit,
  onMainFrameError: () -> Unit,
  onSessionUnauthorized: () -> Unit,
  onBlockedNavigation: () -> Unit,
): WebView {
  return WebView(context).apply {
    layoutParams =
      ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
      )

    // Cookie de sessão persistente (meetingpanel_session)
    val cookieManager = CookieManager.getInstance()
    cookieManager.setAcceptCookie(true)
    cookieManager.setAcceptThirdPartyCookies(this, false)

    settings.apply {
      javaScriptEnabled = true
      domStorageEnabled = true
      allowFileAccess = false
      allowContentAccess = false
      setSupportMultipleWindows(false)
      javaScriptCanOpenWindowsAutomatically = false
      mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
      cacheMode = WebSettings.LOAD_DEFAULT
      mediaPlaybackRequiresUserGesture = false
      useWideViewPort = true
      loadWithOverviewMode = true
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        safeBrowsingEnabled = false // LAN HTTP privada não usa Safe Browsing externo
      }
    }

    webChromeClient = WebChromeClient()

    webViewClient =
      object : WebViewClient() {
        override fun shouldOverrideUrlLoading(
          view: WebView?,
          request: WebResourceRequest?,
        ): Boolean {
          val target = request?.url?.toString()
          return if (TargetResolver.isWebViewNavigationAllowed(target, expectedHost)) {
            false
          } else {
            onBlockedNavigation()
            true
          }
        }

        override fun onPageFinished(view: WebView?, url: String?) {
          super.onPageFinished(view, url)
          onLoadingChanged(false)
          CookieManager.getInstance().flush()
          if (url != null && url.contains("/remote")) {
            onEnteredRemote()
            if (view != null) onPageReady(view)
          }
        }

        override fun onReceivedError(
          view: WebView?,
          request: WebResourceRequest?,
          error: WebResourceError?,
        ) {
          super.onReceivedError(view, request, error)
          if (request?.isForMainFrame == true) {
            onMainFrameError()
          }
        }

        override fun onReceivedHttpError(
          view: WebView?,
          request: WebResourceRequest?,
          errorResponse: WebResourceResponse?,
        ) {
          super.onReceivedHttpError(view, request, errorResponse)
          val path = request?.url?.path.orEmpty()
          // 401 pairingRequired: sessão expirou (12h operate) ou foi revogada no PC.
          // Nunca trata 403 viewOnly aqui (papel Só Ver continua operando leitura no /remote).
          if (errorResponse?.statusCode == 401 &&
            (request?.isForMainFrame == true || path == "/api/state" || path == "/api/events")
          ) {
            onSessionUnauthorized()
          }
        }
      }
  }
}

private fun triggerRemoteSseRecovery(webView: WebView) {
  val url = webView.url ?: return
  if (!TargetResolver.isWebViewNavigationAllowed(url)) return
  webView.evaluateJavascript(
    """
    (function() {
      try {
        if (location.pathname.indexOf('/remote') === 0) {
          if (typeof retryNow === 'function') { retryNow(); }
          else { window.dispatchEvent(new Event('online')); }
        }
      } catch (_) {}
    })();
    """.trimIndent(),
    null,
  )
}
