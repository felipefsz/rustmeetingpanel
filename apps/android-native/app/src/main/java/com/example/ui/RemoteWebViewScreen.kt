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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.network.TargetResolver
import com.example.system.LiveTimerService
import com.example.ui.theme.LocalMeetingPanelColors

/**
 * Casca WebView fina para `/pair` e `/remote`:
 * - Cookie `meetingpanel_session` persistido em disco com `CookieManager.flush()`
 *   após carregamentos e ao pausar/sair do app.
 * - SSE (`/api/events`) resiliente ao apagar/reacender a tela: preserva a instância
 *   da WebView, evita `pauseTimers()` e aciona `retryNow()`/`online` no retorno.
 * - Guarda estrita de navegação (`TargetResolver.isWebViewNavigationAllowed`), sem
 *   `@JavascriptInterface` exposto ao conteúdo remoto.
 * - Notificação persistente ao vivo (`LiveTimerService`) vinculada estritamente à
 *   duração desta tela e às permissões do papel pareado.
 */
@Composable
fun RemoteWebViewScreen(
  targetUrl: String,
  host: String,
  alias: String = host,
  keepScreenOn: Boolean,
  liveNotificationEnabled: Boolean = false,
  onToggleKeepScreenOn: (Boolean) -> Unit,
  onToggleLiveNotification: (Boolean) -> Unit = {},
  onChangePc: () -> Unit,
  onScanNewQr: () -> Unit,
  onExitApp: () -> Unit,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val haptics = LocalHapticFeedback.current
  val ext = LocalMeetingPanelColors.current

  var isLoading by remember { mutableStateOf(true) }
  var unreachable by remember { mutableStateOf(false) }
  var sessionExpired by remember { mutableStateOf(false) }
  var blockedBanner by remember { mutableStateOf<String?>(null) }
  var showExitDialog by remember { mutableStateOf(false) }
  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var hasEnteredRemote by remember(targetUrl) { mutableStateOf(!targetUrl.contains("/pair")) }

  val notificationPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) {
        onToggleLiveNotification(true)
      } else {
        onToggleLiveNotification(false)
      }
    }

  val hasNotificationPermission: () -> Boolean = {
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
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

  // Confirmação antes de sair do /remote por gesto/botão Voltar acidental
  BackHandler {
    val wv = webViewRef
    if (wv != null && wv.canGoBack() && !unreachable && !sessionExpired) {
      wv.goBack()
    } else {
      showExitDialog = true
    }
  }

  Column(
    modifier =
      Modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .navigationBarsPadding()
  ) {
    // Barra compacta da casca (status do PC, Wake Lock, Notificação e Trocar PC)
    Surface(
      color = MaterialTheme.colorScheme.surface,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column {
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .statusBarsPadding()
              .padding(horizontal = 10.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Box(
            modifier =
              Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (unreachable) ext.wine else ext.online)
          )
          Text(
            text = alias.ifBlank { "$host:${TargetResolver.SERVER_PORT}" },
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )

          FilterChip(
            selected = keepScreenOn,
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onToggleKeepScreenOn(!keepScreenOn)
            },
            label = {
              Text(
                text = stringResource(R.string.remote_keep_screen_on),
                maxLines = 1,
              )
            },
            leadingIcon = {
              Icon(
                imageVector = Icons.Rounded.BrightnessHigh,
                contentDescription = stringResource(R.string.remote_keep_screen_on_cd),
                modifier = Modifier.size(16.dp),
              )
            },
            colors =
              FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
              ),
            modifier = Modifier.minimumInteractiveComponentSize().testTag("wake_lock_toggle"),
          )

          FilterChip(
            selected = liveNotificationEnabled && hasNotificationPermission(),
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              if (liveNotificationEnabled) {
                onToggleLiveNotification(false)
              } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !hasNotificationPermission()
              ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
              } else {
                onToggleLiveNotification(true)
              }
            },
            label = {
              Text(
                text = stringResource(R.string.remote_live_notif),
                maxLines = 1,
              )
            },
            leadingIcon = {
              Icon(
                imageVector = Icons.Rounded.NotificationsActive,
                contentDescription = stringResource(R.string.remote_live_notif_cd),
                modifier = Modifier.size(16.dp),
              )
            },
            colors =
              FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
              ),
            modifier = Modifier.minimumInteractiveComponentSize().testTag("live_notification_toggle"),
          )

          TextButton(
            onClick = {
              LiveTimerService.stop(context)
              onChangePc()
            },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("change_pc_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.SwapHoriz,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(stringResource(R.string.remote_change_pc))
          }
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

    // Banner se navegação externa foi bloqueada pela guarda
    blockedBanner?.let { warning ->
      Surface(
        color = ext.wine,
        modifier = Modifier.fillMaxWidth(),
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

    // Conteúdo WebView + overlay de recuperação quando PC some / sessão expira
    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      AndroidView(
        modifier = Modifier.fillMaxSize().testTag("remote_webview"),
        factory = { ctx ->
          createHardenedRemoteWebView(
            context = ctx,
            expectedHost = host,
            onLoadingChanged = { loading -> isLoading = loading },
            onEnteredRemote = { hasEnteredRemote = true },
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
    }
  }

  if (showExitDialog) {
    AlertDialog(
      onDismissRequest = { showExitDialog = false },
      title = { Text(stringResource(R.string.remote_exit_title)) },
      text = { Text(stringResource(R.string.remote_exit_body)) },
      confirmButton = {
        Button(
          onClick = { showExitDialog = false },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("exit_stay_button"),
        ) {
          Text(stringResource(R.string.remote_exit_stay))
        }
      },
      dismissButton = {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          TextButton(
            onClick = {
              showExitDialog = false
              LiveTimerService.stop(context)
              onChangePc()
            },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("exit_switch_pc_button"),
          ) {
            Text(stringResource(R.string.remote_exit_switch))
          }
          TextButton(
            onClick = {
              showExitDialog = false
              LiveTimerService.stop(context)
              onExitApp()
            },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("exit_close_app_button"),
          ) {
            Text(stringResource(R.string.remote_exit_close), color = ext.wine)
          }
        }
      },
    )
  }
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
