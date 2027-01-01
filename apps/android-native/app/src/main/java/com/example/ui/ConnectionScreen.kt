package com.example.ui

import android.app.StatusBarManager
import android.content.ClipboardManager
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.HomeTab
import com.example.MainUiState
import com.example.R
import com.example.core.UpdateChannel
import com.example.system.BiometricGate
import com.example.system.SalaoTileService
import com.example.ui.remote.CollapsibleCategory
import com.example.ui.shell.glassBorder
import com.example.ui.shell.statusBarTopInset
import com.example.ui.shell.contentNavBottomPadding
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.PanelMotion
import com.example.ui.theme.PanelRadius
import com.example.ui.update.UpdateSection
import com.example.update.UpdateUiState
import kotlin.math.roundToInt

/**
 * Tela inicial / de conexão minimalista e focada (HIG × Things × /painel × One UI):
 * - Um único ponto focal acima da dobra: reconectar ao PC online ou escanear QR.
 * - Endereço manual revelado sob demanda (aberto automaticamente se houver texto ou erro).
 * - Idioma, biometria, atalho rápido, diagnóstico e guia de papéis ficam organizados
 *   no menu de Configurações (bottom sheet), sem poluir a tela principal.
 */
@OptIn(ExperimentalMaterial3Api::class)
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
  onPreviewClick: () -> Unit = {},
  // Atualização do app (canal/manual) nas configurações da tela inicial.
  updateState: UpdateUiState? = null,
  onSelectUpdateChannel: (UpdateChannel) -> Unit = {},
  onToggleUpdateWifiOnly: (Boolean) -> Unit = {},
  onCheckUpdateNow: () -> Unit = {},
  onOpenUpdateOffer: () -> Unit = {},
  onRefreshInstallPermission: () -> Unit = {},
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val clipboardManager = remember(context) { context.getSystemService(ClipboardManager::class.java) }
  val readClipboardText: () -> String? = {
    clipboardManager?.primaryClip
      ?.takeIf { it.itemCount > 0 }
      ?.getItemAt(0)
      ?.coerceToText(context)
      ?.toString()
  }
  val scrollState = rememberScrollState()

  val biometricSupported = remember(context) { BiometricGate.canAuthenticate(context) }
  var biometricUnavailableShown by remember { mutableStateOf(false) }
  var tileFeedbackRes by remember { mutableStateOf<Int?>(null) }
  var showSettingsSheet by remember { mutableStateOf(false) }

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
        .background(
          Brush.verticalGradient(
            listOf(
              ext.treasures.copy(alpha = if (ext.isDark) 0.08f else 0.04f),
              MaterialTheme.colorScheme.background,
              MaterialTheme.colorScheme.background,
            )
          )
        )
        // Topo E bottom fora do safeDrawing (bloco 36): o conteúdo
        // rola atrás da status bar e da nav transparentes (véu
        // glass no MainActivity); os respiros de início/fim do
        // scroll carregam os insets sem dobrar.
        .windowInsetsPadding(
          WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
        )
        .imePadding(),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier =
        Modifier
          .widthIn(max = if (isTwoPane) 1000.dp else 500.dp)
          .fillMaxWidth()
          .verticalScroll(scrollState)
          .padding(
            start = 20.dp,
            end = 20.dp,
            top = statusBarTopInset() + 18.dp,
            bottom = contentNavBottomPadding(minGap = 18.dp),
          ),
      verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
      BrandHeaderBar(
        hasWifi = uiState.hasWifi,
        onSettingsClick = {
          haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          showSettingsSheet = true
        },
        onHelpClick = {
          haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onHelpClick()
        },
      )

      ProjectSignatureBar()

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
          horizontalArrangement = Arrangement.spacedBy(24.dp),
          verticalAlignment = Alignment.Top,
        ) {
          Column(
            modifier = Modifier.weight(1.05f),
            verticalArrangement = Arrangement.spacedBy(18.dp),
          ) {
            ConnectionPrimaryColumn(
              uiState = uiState,
              isInvalidInputError = isInvalidInputError,
              clipboardTextProvider = readClipboardText,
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
            )
          }

          Column(
            modifier = Modifier.weight(0.95f),
            verticalArrangement = Arrangement.spacedBy(18.dp),
          ) {
            PreflightPane(
              state = uiState.preflightState,
              aliasForHost = uiState::aliasOrHost,
              onRefreshClick = onRefreshPreflightClick,
              onScanQrClick = onScanQrClick,
            )
          }
        }
      } else {
        AnimatedContent(
          targetState = uiState.activeHomeTab,
          transitionSpec = {
            (fadeIn(tween(PanelMotion.STANDARD_MS, easing = PanelMotion.ease)) +
              slideInVertically(tween(PanelMotion.STANDARD_MS, easing = PanelMotion.ease)) { it / 28 })
              .togetherWith(fadeOut(tween(PanelMotion.QUICK_MS, easing = PanelMotion.ease)))
          },
          label = "homeTab",
        ) { activeTab ->
          Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            if (activeTab == HomeTab.PREFLIGHT) {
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
                clipboardTextProvider = readClipboardText,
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
              )
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(12.dp))
    }
  }

  if (showSettingsSheet) {
    HomeSettingsSheet(
      uiState = uiState,
      biometricSupported = biometricSupported,
      biometricUnavailableShown = biometricUnavailableShown,
      tileFeedbackRes = tileFeedbackRes,
      languageChoice = languageChoice,
      onSelectLanguage = onSelectLanguage,
      onToggleBiometricLock = handleBiometricToggle,
      onPinQuickTileClick = handlePinTile,
      onRunConnectionTestClick = onRunConnectionTestClick,
      onScanQrClick = {
        showSettingsSheet = false
        onScanQrClick()
      },
      onHelpClick = {
        showSettingsSheet = false
        onHelpClick()
      },
      onPreviewClick = {
        showSettingsSheet = false
        onPreviewClick()
      },
      updateState = updateState,
      onSelectUpdateChannel = onSelectUpdateChannel,
      onToggleUpdateWifiOnly = onToggleUpdateWifiOnly,
      onCheckUpdateNow = onCheckUpdateNow,
      onOpenUpdateOffer = {
        showSettingsSheet = false
        onOpenUpdateOffer()
      },
      onRefreshInstallPermission = onRefreshInstallPermission,
      onDismiss = { showSettingsSheet = false },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeSettingsSheet(
  uiState: MainUiState,
  biometricSupported: Boolean,
  biometricUnavailableShown: Boolean,
  tileFeedbackRes: Int?,
  languageChoice: String,
  onSelectLanguage: (String) -> Unit,
  onToggleBiometricLock: (Boolean) -> Unit,
  onPinQuickTileClick: () -> Unit,
  onRunConnectionTestClick: () -> Unit,
  onScanQrClick: () -> Unit,
  onHelpClick: () -> Unit,
  onPreviewClick: () -> Unit,
  updateState: UpdateUiState? = null,
  onSelectUpdateChannel: (UpdateChannel) -> Unit = {},
  onToggleUpdateWifiOnly: (Boolean) -> Unit = {},
  onCheckUpdateNow: () -> Unit = {},
  onOpenUpdateOffer: () -> Unit = {},
  onRefreshInstallPermission: () -> Unit = {},
  onDismiss: () -> Unit,
) {
  val ext = LocalMeetingPanelColors.current
  val context = LocalContext.current
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var openSettingsCategory by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>("home_settings_category_language") }
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.background,
    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
  ) {
    // Sheet é outra janela: sem re-prover, stringResource volta ao
    // idioma do sistema (configurações inicial em PT com app em EN).
    CompositionLocalProvider(
      LocalContext provides context,
      LocalConfiguration provides context.resources.configuration,
    ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .sheetCap()
          .imePadding()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp)
          .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Text(
        text = stringResource(R.string.settings_sheet_title),
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onBackground,
      )

      CollapsibleCategory(
        title = stringResource(R.string.settings_section_language),
        testTag = "home_settings_category_language",
        expandedOverride = openSettingsCategory == "home_settings_category_language",
        onExpandedChange = { open -> openSettingsCategory = if (open) "home_settings_category_language" else null },
      ) {
        LanguageSelector(languageChoice, onSelectLanguage)
      }

      if (updateState != null) {
        CollapsibleCategory(
          title = stringResource(R.string.update_section_title),
          testTag = "home_settings_category_update",
          expandedOverride = openSettingsCategory == "home_settings_category_update",
          onExpandedChange = { open -> openSettingsCategory = if (open) "home_settings_category_update" else null },
          initiallyExpanded = false,
        ) {
        UpdateSection(
          state = updateState,
          onRefreshInstallPermission = onRefreshInstallPermission,
          onSelectChannel = onSelectUpdateChannel,
          onToggleWifiOnly = onToggleUpdateWifiOnly,
          onCheckNow = onCheckUpdateNow,
          onOpenOffer = onOpenUpdateOffer,
          modifier = Modifier.testTag("home_settings_update_section"),
        )
        }
      }

      CollapsibleCategory(
        title = stringResource(R.string.settings_section_security),
        testTag = "home_settings_category_security",
        expandedOverride = openSettingsCategory == "home_settings_category_security",
        onExpandedChange = { open -> openSettingsCategory = if (open) "home_settings_category_security" else null },
        initiallyExpanded = false,
      ) {
      SecurityAndSystemCard(
        biometricLockEnabled = uiState.biometricLockEnabled,
        biometricSupported = biometricSupported,
        canPinQuickTile = SalaoTileService.canRequestPinTile(),
        tileFeedbackRes = tileFeedbackRes,
        biometricUnavailableShown = biometricUnavailableShown,
        onToggleBiometricLock = onToggleBiometricLock,
        onPinQuickTileClick = onPinQuickTileClick,
      )
      RolesAndSecurityCard()
      }

      CollapsibleCategory(
        title = stringResource(R.string.settings_section_diagnostics),
        testTag = "home_settings_category_diagnostics",
        expandedOverride = openSettingsCategory == "home_settings_category_diagnostics",
        onExpandedChange = { open -> openSettingsCategory = if (open) "home_settings_category_diagnostics" else null },
        initiallyExpanded = false,
      ) {
      ConnectionTestCard(
        state = uiState.connectionTest,
        enabled = !uiState.isConnecting,
        onRunTest = onRunConnectionTestClick,
        onScanQrClick = onScanQrClick,
      )
      }

      CollapsibleCategory(
        title = stringResource(R.string.settings_section_help),
        testTag = "home_settings_category_help",
        expandedOverride = openSettingsCategory == "home_settings_category_help",
        onExpandedChange = { open -> openSettingsCategory = if (open) "home_settings_category_help" else null },
        initiallyExpanded = false,
      ) {
      OutlinedButton(
        onClick = onHelpClick,
        shape = RoundedCornerShape(PanelRadius.button),
        border = BorderStroke(1.dp, ext.hairline),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
      ) {
        Icon(Icons.AutoMirrored.Rounded.HelpOutline, null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.settings_reopen_guide))
      }

      var showTutorial by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
      OutlinedButton(
        onClick = { showTutorial = true },
        shape = RoundedCornerShape(PanelRadius.button),
        border = BorderStroke(1.dp, ext.hairline),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("home_settings_tutorial_button"),
      ) {
        Icon(Icons.AutoMirrored.Rounded.HelpOutline, null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.tutorial_open))
      }
      if (showTutorial) TutorialSheet(onDismiss = { showTutorial = false })

      TextButton(
        onClick = onPreviewClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("open_preview_button"),
      ) {
        Icon(
          Icons.Rounded.Visibility,
          contentDescription = null,
          tint = ext.muted,
          modifier = Modifier.size(17.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
          text = stringResource(R.string.preview_open_button),
          color = ext.muted,
          style = MaterialTheme.typography.labelLarge,
        )
      }
      }
    }
    }
  }
}

@Composable
internal fun ProjectSignatureBar(modifier: Modifier = Modifier) {
  val ext = LocalMeetingPanelColors.current
  Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Box(Modifier.weight(1.35f).height(3.dp).clip(CircleShape).background(ext.treasures))
    Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(ext.ministry))
    Box(Modifier.weight(1.1f).height(3.dp).clip(CircleShape).background(ext.wine))
  }
}

@Composable
private fun HomeTabSwitcher(
  activeTab: HomeTab,
  onSelectTab: (HomeTab) -> Unit,
) {
  val ext = LocalMeetingPanelColors.current
  val tabs =
    listOf(
      Triple(HomeTab.CONNECTION, R.string.nav_tab_connection, Icons.Rounded.Link to "nav_tab_connection"),
      Triple(HomeTab.PREFLIGHT, R.string.nav_tab_preflight, Icons.Rounded.Checklist to "nav_tab_preflight"),
    )
  val selectedIndex = tabs.indexOfFirst { it.first == activeTab }.coerceAtLeast(0)
  val thumbFraction by
    animateFloatAsState(
      targetValue = selectedIndex.toFloat(),
      animationSpec =
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
      label = "homeSegmentedThumb",
    )

  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(PanelRadius.pill),
    color = ext.surfaceSoft,
    border = BorderStroke(1.dp, ext.hairline),
    shadowElevation = 1.dp,
  ) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(4.dp)) {
      val segmentWidth = maxWidth / tabs.size
      Box(modifier = Modifier.fillMaxWidth()) {
        Box(modifier = Modifier.matchParentSize().zIndex(0f)) {
          Box(
            modifier = Modifier
              .offset { IntOffset((segmentWidth.toPx() * thumbFraction).roundToInt(), 0) }
              .width(segmentWidth)
              .fillMaxHeight()
              .clip(RoundedCornerShape(PanelRadius.pill))
              .background(MaterialTheme.colorScheme.surface)
              .border(1.dp, ext.tealAccent, RoundedCornerShape(PanelRadius.pill)),
          )
        }
        Row(modifier = Modifier.fillMaxWidth().zIndex(1f).selectableGroup()) {
        tabs.forEach { (tab, labelRes, iconTag) ->
          val selected = tab == activeTab
          Row(
            modifier =
              Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(PanelRadius.pill))
                .selectable(selected = selected, role = Role.Tab) { onSelectTab(tab) }
                .padding(horizontal = 12.dp)
                .testTag(iconTag.second),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
          ) {
            Icon(
              imageVector = iconTag.first,
              contentDescription = null,
              tint = if (selected) ext.tealAccent else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = stringResource(labelRes),
              style = MaterialTheme.typography.labelLarge,
              fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
              color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
      }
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
) {
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  var manualExpanded by remember { mutableStateOf(false) }
  val showManual = manualExpanded || uiState.targetInput.isNotBlank() || isInvalidInputError

  uiState.quickReconnectPc?.let { quickPc ->
    QuickReconnectCard(
      pc = quickPc,
      showIp = uiState.showIpInSavedList,
      enabled = !uiState.isConnecting,
      onReconnect = { onQuickReconnectClick(quickPc.host) },
    )
  }

  // Cartão principal calmo: foco imediato em Escanear QR; resto sob demanda
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(PanelRadius.card),
    color = MaterialTheme.colorScheme.surface,
    border = glassBorder(),
    shadowElevation = 2.dp,
  ) {
    Column(
      modifier = Modifier.padding(20.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      val hasQuickReconnect = uiState.quickReconnectPc != null
      Button(
        onClick = {
          haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onScanQrClick()
        },
        enabled = !uiState.isConnecting,
        modifier =
          Modifier
            .fillMaxWidth()
            .heightIn(min = if (hasQuickReconnect) 52.dp else 58.dp)
            .testTag("scan_qr_button"),
        shape = RoundedCornerShape(PanelRadius.button),
        border = if (hasQuickReconnect) BorderStroke(1.dp, ext.tealAccent.copy(alpha = 0.35f)) else null,
        elevation =
          ButtonDefaults.buttonElevation(
            defaultElevation = if (hasQuickReconnect) 0.dp else 2.dp,
            pressedElevation = 0.dp,
          ),
        colors =
          ButtonDefaults.buttonColors(
            containerColor =
              if (hasQuickReconnect) MaterialTheme.colorScheme.primaryContainer
              else MaterialTheme.colorScheme.primary,
            contentColor =
              if (hasQuickReconnect) MaterialTheme.colorScheme.onPrimaryContainer
              else MaterialTheme.colorScheme.onPrimary,
          ),
      ) {
        Icon(
          imageVector = Icons.Rounded.QrCodeScanner,
          contentDescription = null,
          modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
          text = stringResource(R.string.scan_qr_button),
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
      }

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
              .heightIn(min = 48.dp)
              .testTag("paste_link_button"),
          shape = RoundedCornerShape(PanelRadius.button),
          border = BorderStroke(1.dp, ext.hairline),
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
              .heightIn(min = 48.dp)
              .testTag("discover_lan_button"),
          shape = RoundedCornerShape(PanelRadius.button),
          border = BorderStroke(1.dp, ext.hairline),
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

      HorizontalDivider(color = ext.hairline.copy(alpha = 0.65f))

      // Revelação progressiva: endereço manual só aparece quando o operador precisa
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(PanelRadius.button))
            .clickable {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              manualExpanded = !showManual
            }
            .padding(horizontal = 4.dp)
            .testTag("manual_address_toggle"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = stringResource(R.string.manual_address_toggle),
          style = MaterialTheme.typography.titleSmall,
          color = ext.muted,
          modifier = Modifier.weight(1f),
        )
        Icon(
          imageVector = if (showManual) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
          contentDescription = null,
          tint = ext.muted,
        )
      }

      AnimatedVisibility(
        visible = showManual,
        enter = expandVertically(tween(PanelMotion.STANDARD_MS, easing = PanelMotion.ease)) + fadeIn(),
        exit = shrinkVertically(tween(PanelMotion.QUICK_MS, easing = PanelMotion.ease)) + fadeOut(),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
            shape = RoundedCornerShape(PanelRadius.button),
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

          OutlinedButton(
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onConnectClick()
            },
            enabled = !uiState.isConnecting,
            modifier =
              Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .testTag("connect_button"),
            shape = RoundedCornerShape(PanelRadius.button),
            border = BorderStroke(1.dp, ext.tealAccent.copy(alpha = 0.55f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = ext.tealAccent),
          ) {
            if (uiState.isConnecting) {
              CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = ext.tealAccent,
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
                fontWeight = FontWeight.Bold,
              )
            }
          }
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

  if (uiState.savedPcs.isEmpty()) ConnectStepsCard()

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
}

/** Como funciona (bloco 28): 3 passos numerados, régua de seção do painel. */
@Composable
private fun ConnectStepsCard() {
  val ext = LocalMeetingPanelColors.current
  val steps =
    listOf(
      R.string.connect_step1 to ext.treasures,
      R.string.connect_step2 to ext.ministry,
      R.string.connect_step3 to ext.wine,
    )
  Surface(
    modifier = Modifier.fillMaxWidth().testTag("connect_steps_card"),
    shape = RoundedCornerShape(PanelRadius.card),
    color = MaterialTheme.colorScheme.surface,
    border = glassBorder(),
    shadowElevation = 1.dp,
  ) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Text(
        stringResource(R.string.connect_steps_title),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
      )
      steps.forEachIndexed { index, (labelRes, accent) ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Box(
            Modifier.size(28.dp).clip(CircleShape).background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              "${index + 1}",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold,
              color = accent,
            )
          }
          Text(
            stringResource(labelRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

@Composable
private fun BrandHeaderBar(
  hasWifi: Boolean,
  onSettingsClick: () -> Unit,
  onHelpClick: () -> Unit,
) {
  val ext = LocalMeetingPanelColors.current
  Row(
    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Surface(
      shape = RoundedCornerShape(14.dp),
      color = MaterialTheme.colorScheme.surface,
      border = glassBorder(),
      shadowElevation = 2.dp,
      modifier = Modifier.size(46.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        PanelLogoMark(heightDp = 28)
      }
    }

    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
      Text(
        text = stringResource(R.string.app_name),
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onBackground,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.testTag("wifi_status_pill"),
      ) {
        Icon(
          imageVector = if (hasWifi) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
          contentDescription = null,
          tint = if (hasWifi) ext.online else ext.wine,
          modifier = Modifier.size(13.dp),
        )
        Text(
          text =
            stringResource(if (hasWifi) R.string.wifi_status_active else R.string.wifi_status_offline),
          style = MaterialTheme.typography.labelMedium,
          color = if (hasWifi) ext.muted else ext.wine,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    Surface(
      shape = CircleShape,
      color = com.example.ui.shell.glassSurfaceColor(false),
      border = glassBorder(),
      shadowElevation = 2.dp,
      modifier =
        Modifier
          .size(48.dp)
          .clip(CircleShape)
          .clickable(onClick = onSettingsClick)
          .testTag("home_settings_button"),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = Icons.Rounded.Settings,
          contentDescription = stringResource(R.string.settings_button_cd),
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(21.dp),
        )
      }
    }

    Surface(
      shape = CircleShape,
      color = com.example.ui.shell.glassSurfaceColor(false),
      border = glassBorder(),
      shadowElevation = 2.dp,
      modifier =
        Modifier
          .size(48.dp)
          .clip(CircleShape)
          .clickable(onClick = onHelpClick)
          .testTag("help_onboarding_button"),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
          contentDescription = stringResource(R.string.help_how_to_pair),
          tint = ext.tealAccent,
          modifier = Modifier.size(21.dp),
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
  Column(
    modifier = Modifier.fillMaxWidth().testTag("discovered_lan_section"),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    if (hosts.isNotEmpty()) {
      Text(
        text = stringResource(R.string.discover_lan_results_title).uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = ext.muted,
      )
      hosts.forEachIndexed { idx, ip ->
        if (idx > 0) {
          HorizontalDivider(color = ext.hairline.copy(alpha = 0.65f))
        }
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .clip(RoundedCornerShape(PanelRadius.control))
              .clickable { onSelectHost(ip) }
              .padding(horizontal = 6.dp, vertical = 8.dp)
              .testTag("discovered_pc_$ip"),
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
    } else if (!isDiscovering) {
      Text(
        text = stringResource(R.string.discover_lan_none),
        style = MaterialTheme.typography.bodySmall,
        color = ext.muted,
      )
    }
  }
}
