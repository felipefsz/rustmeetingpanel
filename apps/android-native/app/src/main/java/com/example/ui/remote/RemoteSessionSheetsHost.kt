package com.example.ui.remote

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.example.R
import com.example.core.RemoteSession
import com.example.core.RemoteState
import com.example.core.UpdateChannel
import com.example.data.DeviceStorage
import com.example.network.RemoteConnection
import com.example.ui.OpeningSongSheet
import com.example.ui.OperatePoster
import com.example.ui.WeekSheet
import com.example.ui.str
import com.example.update.UpdateUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Anfitrião das folhas da sessão (semana, cântico inicial, lower
 * thirds, QR e configurações/informações), isolado de
 * [com.example.ui.RemoteNativeScreen] sem alterar comportamento
 * (modularização 6/8): mesma ordem de composição, mesmos gates —
 * configurações abre mesmo sem conexão, as demais exigem estado.
 */
@Composable
internal fun RemoteSessionSheetsHost(
  currentState: RemoteState?,
  canOperate: Boolean,
  host: String,
  isPreview: Boolean,
  stablePost: Poster,
  stableOperatePost: OperatePoster,
  stableNotice: (String) -> Unit,
  scope: CoroutineScope,
  refreshBusy: Boolean,
  qrFocusId: String,
  session: RemoteSession?,
  effectiveConnection: RemoteConnection,
  themeChoice: String,
  onSelectTheme: (String) -> Unit,
  languageChoice: String,
  onSelectLanguage: (String) -> Unit,
  liveNotifEnabled: Boolean,
  onToggleLiveNotif: (Boolean) -> Unit,
  reduceTransparency: Boolean,
  keepScreenOn: Boolean,
  vibrateOnTimerEnd: Boolean,
  volumeKeysPartNav: Boolean,
  prefs: DeviceStorage,
  onScanNewQr: () -> Unit,
  onChangePc: () -> Unit,
  updateState: UpdateUiState?,
  onSelectUpdateChannel: (UpdateChannel) -> Unit,
  onToggleUpdateWifiOnly: (Boolean) -> Unit,
  onCheckUpdateNow: () -> Unit,
  onOpenUpdateOffer: () -> Unit,
  onRefreshInstallPermission: () -> Unit,
  showWeekSheet: Boolean,
  onDismissWeekSheet: () -> Unit,
  showSongSheet: Boolean,
  onDismissSongSheet: () -> Unit,
  showLowerSheet: Boolean,
  onDismissLowerSheet: () -> Unit,
  showQrManagerSheet: Boolean,
  onDismissQrManagerSheet: () -> Unit,
  showSettingsSheet: Boolean,
  onDismissSettingsSheet: () -> Unit,
) {
  val context = LocalContext.current
  if (showWeekSheet && currentState != null) {
    WeekSheet(
      currentState,
      canOperate,
      host,
      isPreview,
      stableOperatePost,
      stableNotice,
      parentScope = scope,
      refreshBusy = refreshBusy,
    ) { onDismissWeekSheet() }
  }

  if (showSongSheet && currentState != null) {
    OpeningSongSheet(
      currentState,
      canOperate,
      host,
      isPreview,
      stableOperatePost,
      stableNotice,
    ) { onDismissSongSheet() }
  }

  if (showLowerSheet && currentState != null) {
    LowerThirdSheet(
      s = currentState,
      canOperate = canOperate,
      post = stablePost,
      onNotice = stableNotice,
      onDismiss = onDismissLowerSheet,
    )
  }

  if (showQrManagerSheet && currentState != null) {
    QrManagerSheet(
      s = currentState,
      canOperate = canOperate,
      post = stablePost,
      onNotice = stableNotice,
      onDismiss = onDismissQrManagerSheet,
      initialQrId = qrFocusId,
    )
  }

  if (showSettingsSheet) {
    val connLabel =
      when (effectiveConnection) {
        RemoteConnection.LIVE -> context.str(R.string.seal_live)
        RemoteConnection.POLLING -> context.str(R.string.seal_polling)
        RemoteConnection.DOWN -> context.str(R.string.seal_no_connection)
        RemoteConnection.CONNECTING -> context.str(R.string.seal_connecting)
      }
    RemoteSettingsInfoSheet(
      host = host,
      state = currentState,
      session = session,
      connectionLabel = connLabel,
      isPreview = isPreview,
      canOperate = canOperate,
      post = stablePost,
      themeChoice = themeChoice,
      onSelectTheme = onSelectTheme,
      languageChoice = languageChoice,
      onSelectLanguage = onSelectLanguage,
      liveNotifEnabled = liveNotifEnabled,
      onToggleLiveNotif = onToggleLiveNotif,
      reduceTransparency = reduceTransparency,
      onToggleReduceTransparency = { enabled ->
        scope.launch { prefs.setReduceTransparency(enabled) }
      },
      keepScreenOn = keepScreenOn,
      onToggleKeepScreenOn = { enabled ->
        scope.launch { prefs.setKeepScreenOn(enabled) }
      },
      vibrateOnTimerEnd = vibrateOnTimerEnd,
      onToggleVibrateOnTimerEnd = { enabled ->
        scope.launch { prefs.setVibrateOnTimerEnd(enabled) }
        // Pulso de teste ao ligar (bloco 39); prévia não vibra.
        if (enabled && !isPreview) vibrateTestPulse(context)
      },
      volumeKeysPartNav = volumeKeysPartNav,
      onToggleVolumeKeysPartNav = { enabled ->
        scope.launch { prefs.setVolumeKeysPartNav(enabled) }
      },
      onScanNewQr = onScanNewQr,
      onChangePc = onChangePc,
      onDismiss = onDismissSettingsSheet,
      updateState = updateState,
      onSelectUpdateChannel = onSelectUpdateChannel,
      onToggleUpdateWifiOnly = onToggleUpdateWifiOnly,
      onCheckUpdateNow = onCheckUpdateNow,
      onOpenUpdateOffer = {
        onDismissSettingsSheet()
        onOpenUpdateOffer()
      },
      onRefreshInstallPermission = onRefreshInstallPermission,
    )
  }
}
