package com.example.ui

import android.app.StatusBarManager
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.HomeTab
import com.example.MainUiState
import com.example.R
import com.example.system.BiometricGate
import com.example.system.SalaoTileService
import com.example.ui.theme.LocalMeetingPanelColors

@Composable
fun ConnectionScreen(
  uiState: MainUiState,
  isTwoPane: Boolean = false,
  onTargetChange: (String) -> Unit,
  onScanQrClick: () -> Unit,
  onPasteLinkClick: (String?) -> Unit,
  onDiscoverLanClick: () -> Unit,
  onDiscoveredHostClick: (String) -> Unit,
  onConnectClick: () -> Unit,
  onQuickReconnectClick: (String) -> Unit,
  onRunConnectionTestClick: () -> Unit,
  onSavedPcClick: (String) -> Unit,
  onRenamePc: (host: String, alias: String) -> Unit,
  onUnpairPcClick: (String) -> Unit,
  onToggleShowIp: () -> Unit,
  onHelpClick: () -> Unit,
  onSelectTab: (HomeTab) -> Unit = {},
  onRefreshPreflightClick: () -> Unit = {},
  onToggleBiometricLock: (Boolean) -> Unit = {},
  languageChoice: String = "system",
  onSelectLanguage: (String) -> Unit = {},
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val clipboardManager = LocalClipboardManager.current
  val scrollState = rememberScrollState()

  val biometricSupported = remember(context) { BiometricGate.canAuthenticate(context) }
  var biometricUnavailableShown by remember { mutableStateOf(false) }
  var tileFeedbackRes by remember { mutableStateOf<Int?>(null) }

  val isInvalidInputError =
    uiState.feedback?.isError == true && uiState.feedback.messageRes == R.string.err_invalid_target

  val handleBiometricToggle: (Boolean) -> Unit = { next ->
    if (next && !BiometricGate.canAuthenticate(context)) {
      biometricUnavailableShown = true
    } else {
      biometricUnavailableShown = false
      onToggleBiometricLock(next)
    }
  }

  val handlePinTile: () -> Unit = {
    SalaoTileService.requestPinTile(context) { resultCode ->
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        tileFeedbackRes =
          when (resultCode) {
            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> R.string.tile_pin_added
            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> R.string.tile_pin_already
            else -> null
          }
      }
    }
  }

  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .imePadding(),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier =
        Modifier
          .widthIn(max = if (isTwoPane) 1040.dp else 520.dp)
          .fillMaxWidth()
          .verticalScroll(scrollState)
          .padding(horizontal = 18.dp, vertical = 20.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // Cabeçalho com marca, pílula ao vivo de Wi-Fi e botão ? (Como parear)
      BrandHeaderBar(
        hasWifi = uiState.hasWifi,
        onHelpClick = {
          haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onHelpClick()
        },
      )

      // Idioma do app (antes do pareamento também): pílula glass, aplica na hora.
      LanguageSelector(languageChoice, onSelectLanguage)

      if (!isTwoPane) {
        HomeTabSwitcher(
          activeTab = uiState.activeHomeTab,
          onSelectTab = { tab ->
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onSelectTab(tab)
          },
        )
      }

      if (isTwoPane) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(20.dp),
          verticalAlignment = Alignment.Top,
        ) {
          Column(
            modifier = Modifier.weight(1.05f),
            verticalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            ConnectionPrimaryColumn(
              uiState = uiState,
              isInvalidInputError = isInvalidInputError,
              clipboardTextProvider = { clipboardManager.getText()?.text },
              onTargetChange = onTargetChange,
              onScanQrClick = onScanQrClick,
              onPasteLinkClick = onPasteLinkClick,
              onDiscoverLanClick = onDiscoverLanClick,
              onDiscoveredHostClick = onDiscoveredHostClick,
              onConnectClick = onConnectClick,
              onQuickReconnectClick = onQuickReconnectClick,
              onSavedPcClick = onSavedPcClick,
              onRenamePc = onRenamePc,
              onUnpairPcClick = onUnpairPcClick,
              onToggleShowIp = onToggleShowIp,
              biometricSupported = biometricSupported,
              biometricUnavailableShown = biometricUnavailableShown,
              tileFeedbackRes = tileFeedbackRes,
              onToggleBiometricLock = handleBiometricToggle,
              onPinQuickTileClick = handlePinTile,
            )
          }

          Column(
            modifier = Modifier.weight(0.95f),
            verticalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            PreflightPane(
              state = uiState.preflightState,
              aliasForHost = uiState::aliasOrHost,
              onRefreshClick = onRefreshPreflightClick,
              onScanQrClick = onScanQrClick,
            )
            ConnectionTestCard(
              state = uiState.connectionTest,
              enabled = !uiState.isConnecting,
              onRunTest = onRunConnectionTestClick,
              onScanQrClick = onScanQrClick,
            )
          }
        }
      } else if (uiState.activeHomeTab == HomeTab.PREFLIGHT) {
        PreflightPane(
          state = uiState.preflightState,
          aliasForHost = uiState::aliasOrHost,
          onRefreshClick = onRefreshPreflightClick,
          onScanQrClick = onScanQrClick,
        )
      } else {
        ConnectionPrimaryColumn(
          uiState = uiState,
          isInvalidInputError = isInvalidInputError,
          clipboardTextProvider = { clipboardManager.getText()?.text },
          onTargetChange = onTargetChange,
          onScanQrClick = onScanQrClick,
          onPasteLinkClick = onPasteLinkClick,
          onDiscoverLanClick = onDiscoverLanClick,
          onDiscoveredHostClick = onDiscoveredHostClick,
          onConnectClick = onConnectClick,
          onQuickReconnectClick = onQuickReconnectClick,
          onSavedPcClick = onSavedPcClick,
          onRenamePc = onRenamePc,
          onUnpairPcClick = onUnpairPcClick,
          onToggleShowIp = onToggleShowIp,
          biometricSupported = biometricSupported,
          biometricUnavailableShown = biometricUnavailableShown,
          tileFeedbackRes = tileFeedbackRes,
          onToggleBiometricLock = handleBiometricToggle,
          onPinQuickTileClick = handlePinTile,
          connectionTestBlock = {
            ConnectionTestCard(
              state = uiState.connectionTest,
              enabled = !uiState.isConnecting,
              onRunTest = onRunConnectionTestClick,
              onScanQrClick = onScanQrClick,
            )
          },
        )
      }
    }
  }
}

@Composable
private fun HomeTabSwitcher(
  activeTab: HomeTab,
  onSelectTab: (HomeTab) -> Unit,
) {
  val ext = LocalMeetingPanelColors.current
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.small,
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, ext.hairline),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(4.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      HomeTabItem(
        label = stringResource(R.string.nav_tab_connection),
        icon = Icons.Rounded.Link,
        selected = activeTab == HomeTab.CONNECTION,
        testTag = "nav_tab_connection",
        onClick = { onSelectTab(HomeTab.CONNECTION) },
        modifier = Modifier.weight(1f),
      )
      HomeTabItem(
        label = stringResource(R.string.nav_tab_preflight),
        icon = Icons.Rounded.Checklist,
        selected = activeTab == HomeTab.PREFLIGHT,
        testTag = "nav_tab_preflight",
        onClick = { onSelectTab(HomeTab.PREFLIGHT) },
        modifier = Modifier.weight(1f),
      )
    }
  }
}

@Composable
private fun HomeTabItem(
  label: String,
  icon: ImageVector,
  selected: Boolean,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val ext = LocalMeetingPanelColors.current
  Surface(
    shape = MaterialTheme.shapes.small,
    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
    modifier =
      modifier
        .height(48.dp)
        .minimumInteractiveComponentSize()
        .clip(MaterialTheme.shapes.small)
        .clickable(onClick = onClick)
        .testTag(testTag),
  ) {
    Row(
      modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else ext.muted,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else ext.muted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun ConnectionPrimaryColumn(
  uiState: MainUiState,
  isInvalidInputError: Boolean,
  clipboardTextProvider: () -> String?,
  onTargetChange: (String) -> Unit,
  onScanQrClick: () -> Unit,
  onPasteLinkClick: (String?) -> Unit,
  onDiscoverLanClick: () -> Unit,
  onDiscoveredHostClick: (String) -> Unit,
  onConnectClick: () -> Unit,
  onQuickReconnectClick: (String) -> Unit,
  onSavedPcClick: (String) -> Unit,
  onRenamePc: (host: String, alias: String) -> Unit,
  onUnpairPcClick: (String) -> Unit,
  onToggleShowIp: () -> Unit,
  biometricSupported: Boolean,
  biometricUnavailableShown: Boolean,
  tileFeedbackRes: Int?,
  onToggleBiometricLock: (Boolean) -> Unit,
  onPinQuickTileClick: () -> Unit,
  connectionTestBlock: (@Composable () -> Unit)? = null,
) {
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current

  // Atalho rápido para reconectar ao último PC online
  uiState.quickReconnectPc?.let { quickPc ->
    QuickReconnectCard(
      pc = quickPc,
      showIp = uiState.showIpInSavedList,
      enabled = !uiState.isConnecting,
      onReconnect = { onQuickReconnectClick(quickPc.host) },
    )
  }

  // Cartão principal de pareamento e conexão
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, ext.hairline),
    shadowElevation = 2.dp,
  ) {
    Column(
      modifier = Modifier.padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      StepLine(
        number = stringResource(R.string.step_1_bold),
        text = stringResource(R.string.step_1_text),
      )
      StepLine(
        number = stringResource(R.string.step_2_bold),
        text = stringResource(R.string.step_2_text),
      )
      StepLine(
        number = stringResource(R.string.step_3_bold),
        text = stringResource(R.string.step_3_text),
      )

      // Ação principal: QR nativo 100% no aparelho
      Button(
        onClick = {
          haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onScanQrClick()
        },
        enabled = !uiState.isConnecting,
        modifier =
          Modifier
            .fillMaxWidth()
            .height(52.dp)
            .minimumInteractiveComponentSize()
            .testTag("scan_qr_button"),
        shape = MaterialTheme.shapes.small,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
      ) {
        Icon(
          imageVector = Icons.Rounded.QrCodeScanner,
          contentDescription = null,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = stringResource(R.string.scan_qr_button),
          style = MaterialTheme.typography.labelLarge,
        )
      }

      // Linha de atalhos: Colar link + Procurar PC na rede (sob demanda)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onPasteLinkClick(clipboardTextProvider())
          },
          enabled = !uiState.isConnecting,
          modifier =
            Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .testTag("paste_link_button"),
          shape = MaterialTheme.shapes.small,
        ) {
          Icon(
            imageVector = Icons.Rounded.ContentPaste,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = stringResource(R.string.paste_link_button),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        OutlinedButton(
          onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onDiscoverLanClick()
          },
          enabled = !uiState.isConnecting && !uiState.isDiscoveringLan && uiState.hasWifi,
          modifier =
            Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .testTag("discover_lan_button"),
          shape = MaterialTheme.shapes.small,
        ) {
          if (uiState.isDiscoveringLan) {
            CircularProgressIndicator(
              modifier = Modifier.size(14.dp),
              strokeWidth = 2.dp,
              color = ext.tealAccent,
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = stringResource(R.string.discover_lan_scanning),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          } else {
            Icon(
              imageVector = Icons.Rounded.Search,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = stringResource(R.string.discover_lan_button),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }

      // Resultado da busca sob demanda na sub-rede /24
      if (uiState.hasScannedLanOnce || uiState.discoveredHosts.isNotEmpty()) {
        DiscoveredLanSection(
          isDiscovering = uiState.isDiscoveringLan,
          hosts = uiState.discoveredHosts,
          onSelectHost = { host ->
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onDiscoveredHostClick(host)
          },
        )
      }

      HorizontalDivider(color = ext.hairline)

      // Campo manual: exemplo somente como placeholder; erro exibido apenas ao Conectar
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          text = stringResource(R.string.target_label),
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
        OutlinedTextField(
          value = uiState.targetInput,
          onValueChange = onTargetChange,
          singleLine = true,
          enabled = !uiState.isConnecting,
          isError = isInvalidInputError,
          placeholder = {
            Text(
              text = stringResource(R.string.target_placeholder),
              color = ext.muted,
            )
          },
          trailingIcon = {
            if (uiState.targetInput.isNotEmpty() && !uiState.isConnecting) {
              IconButton(
                onClick = { onTargetChange("") },
                modifier =
                  Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("clear_target_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Clear,
                  contentDescription = stringResource(R.string.clear_input_cd),
                )
              }
            }
          },
          keyboardOptions =
            KeyboardOptions(
              keyboardType = KeyboardType.Uri,
              imeAction = ImeAction.Go,
              autoCorrectEnabled = false,
            ),
          keyboardActions = KeyboardActions(onGo = { onConnectClick() }),
          shape = MaterialTheme.shapes.small,
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = ext.tealAccent,
              unfocusedBorderColor = ext.hairline,
              errorBorderColor = ext.wine,
              focusedContainerColor = MaterialTheme.colorScheme.background,
              unfocusedContainerColor = MaterialTheme.colorScheme.background,
            ),
          modifier = Modifier.fillMaxWidth().testTag("target_input"),
        )
      }

      Button(
        onClick = {
          haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onConnectClick()
        },
        enabled = !uiState.isConnecting,
        modifier =
          Modifier
            .fillMaxWidth()
            .height(52.dp)
            .minimumInteractiveComponentSize()
            .testTag("connect_button"),
        shape = MaterialTheme.shapes.small,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
      ) {
        if (uiState.isConnecting) {
          CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.onPrimary,
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = stringResource(R.string.connecting_button),
            style = MaterialTheme.typography.labelLarge,
          )
        } else {
          Text(
            text = stringResource(R.string.connect_button),
            style = MaterialTheme.typography.labelLarge,
          )
        }
      }

      uiState.feedback?.let { feedback ->
        Text(
          text = stringResource(feedback.messageRes),
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.SemiBold,
          color = if (feedback.isError) MaterialTheme.colorScheme.error else ext.tealAccent,
          modifier =
            Modifier
              .fillMaxWidth()
              .semantics { liveRegion = LiveRegionMode.Polite }
              .testTag("connection_message"),
        )
      }
    }
  }

  connectionTestBlock?.invoke()

  // Computadores salvos com apelido, semana ativa, exibição opcional do IP e Desparear
  if (uiState.savedPcs.isNotEmpty()) {
    SavedPcsSection(
      savedPcs = uiState.savedPcs,
      reachability = uiState.reachability,
      sessionValidity = uiState.sessionValidity,
      showIp = uiState.showIpInSavedList,
      enabled = !uiState.isConnecting,
      onToggleShowIp = onToggleShowIp,
      onSavedPcClick = onSavedPcClick,
      onRenamePc = onRenamePc,
      onUnpairPcClick = onUnpairPcClick,
    )
  }

  // Mesa de som: trava biométrica opt-in + atalho nas Configurações Rápidas
  SecurityAndSystemCard(
    biometricLockEnabled = uiState.biometricLockEnabled,
    biometricSupported = biometricSupported,
    canPinQuickTile = SalaoTileService.canRequestPinTile(),
    tileFeedbackRes = tileFeedbackRes,
    biometricUnavailableShown = biometricUnavailableShown,
    onToggleBiometricLock = onToggleBiometricLock,
    onPinQuickTileClick = onPinQuickTileClick,
  )

  // Guia expansível de papéis Operar / Só ver e aviso HTTP LAN
  RolesAndSecurityCard()
}

@Composable
private fun BrandHeaderBar(
  hasWifi: Boolean,
  onHelpClick: () -> Unit,
) {
  val ext = LocalMeetingPanelColors.current
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.weight(1f),
      ) {
        PanelLogoMark(heightDp = 34)
        Column {
          Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
          )
          Text(
            text = stringResource(R.string.app_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = ext.muted,
          )
        }
      }

      IconButton(
        onClick = onHelpClick,
        modifier =
          Modifier
            .minimumInteractiveComponentSize()
            .testTag("help_onboarding_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
          contentDescription = stringResource(R.string.help_how_to_pair),
          tint = ext.tealAccent,
        )
      }
    }

    // Pílula ao vivo de status do Wi-Fi
    Surface(
      shape = RoundedCornerShape(999.dp),
      color = if (hasWifi) MaterialTheme.colorScheme.surface else ext.wineSoft,
      border =
        BorderStroke(
          1.dp,
          if (hasWifi) ext.hairline else ext.wine.copy(alpha = 0.45f),
        ),
      modifier = Modifier.testTag("wifi_status_pill"),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
          imageVector = if (hasWifi) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
          contentDescription = null,
          tint = if (hasWifi) ext.online else ext.wine,
          modifier = Modifier.size(15.dp),
        )
        Text(
          text =
            stringResource(if (hasWifi) R.string.wifi_status_active else R.string.wifi_status_offline),
          style = MaterialTheme.typography.labelMedium,
          color = if (hasWifi) MaterialTheme.colorScheme.onSurface else ext.wine,
        )
      }
    }
  }
}

@Composable
private fun DiscoveredLanSection(
  isDiscovering: Boolean,
  hosts: List<String>,
  onSelectHost: (String) -> Unit,
) {
  val ext = LocalMeetingPanelColors.current
  Surface(
    modifier = Modifier.fillMaxWidth().testTag("discovered_lan_section"),
    shape = MaterialTheme.shapes.small,
    color = ext.surfaceSoft,
    border = BorderStroke(1.dp, ext.hairline),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (hosts.isNotEmpty()) {
        Text(
          text = stringResource(R.string.discover_lan_results_title).uppercase(),
          style = MaterialTheme.typography.labelSmall,
          color = ext.muted,
        )
        Text(
          text = stringResource(R.string.discover_lan_use_hint),
          style = MaterialTheme.typography.bodySmall,
          color = ext.muted,
        )
        hosts.forEach { ip ->
          Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, ext.hairline),
            modifier =
              Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.small)
                .minimumInteractiveComponentSize()
                .clickable { onSelectHost(ip) }
                .testTag("discovered_pc_$ip"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Box(
                modifier =
                  Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(ext.online)
              )
              Text(
                text = ip,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
              )
              Text(
                text = stringResource(R.string.pc_status_online),
                style = MaterialTheme.typography.labelSmall,
                color = ext.online,
              )
            }
          }
        }
      } else if (!isDiscovering) {
        Text(
          text = stringResource(R.string.discover_lan_none),
          style = MaterialTheme.typography.bodySmall,
          color = ext.muted,
        )
      }
    }
  }
}

@Composable
private fun StepLine(
  number: String,
  text: String,
) {
  val ext = LocalMeetingPanelColors.current
  Text(
    text =
      buildAnnotatedString {
        withStyle(
          SpanStyle(
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
          )
        ) {
          append(number)
          append(" ")
        }
        withStyle(SpanStyle(color = ext.muted)) { append(text) }
      },
    style = MaterialTheme.typography.bodyMedium,
  )
}
