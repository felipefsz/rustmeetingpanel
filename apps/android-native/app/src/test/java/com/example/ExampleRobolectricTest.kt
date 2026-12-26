package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.core.Legal
import com.example.data.DevicePrefsRepository
import com.example.data.SavedPc
import com.example.network.LanProber
import com.example.network.SessionCheckResult
import com.example.network.SessionCookieStore
import com.example.ui.ConnectionScreen
import com.example.ui.OnboardingScreen
import com.example.ui.theme.MeetingPanelTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w411dp-h891dp")
// Compose 1.11 (BOM 2026.06.01) desenha Canvas/ícones vetoriais/elevations que
// o modo LEGACY do Robolectric simula com shadows incompletos (no-op ou
// método nativo sem shadow); NATIVE usa o pipeline gráfico real do Android.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExampleRobolectricTest {

  @get:Rule val composeTestRule = createComposeRule()

  private class FakePrefsRepository(initialOnboardingSeen: Boolean = true) : DevicePrefsRepository {
    private val pcsFlow = MutableStateFlow<List<SavedPc>>(emptyList())
    private val keepScreenFlow = MutableStateFlow(false)
    private val onboardingFlow = MutableStateFlow(initialOnboardingSeen)
    private val biometricFlow = MutableStateFlow(false)
    private val liveNotificationFlow = MutableStateFlow(false)
    private val acceptedTermsFlow = MutableStateFlow(Legal.TERMS_VERSION)

    override val savedPcs: Flow<List<SavedPc>> = pcsFlow
    override val keepScreenOn: Flow<Boolean> = keepScreenFlow
    override val onboardingSeen: Flow<Boolean> = onboardingFlow
    override val biometricLockEnabled: Flow<Boolean> = biometricFlow
    override val liveNotificationEnabled: Flow<Boolean> = liveNotificationFlow
    override val acceptedTermsVersion: Flow<String> = acceptedTermsFlow

    override suspend fun savePc(host: String, nowEpochMs: Long) {
      val prev = pcsFlow.value.firstOrNull { it.host == host }
      val next =
        SavedPc(
          host = host,
          lastUsedEpochMs = nowEpochMs,
          alias = prev?.alias.orEmpty(),
          lastMeetingLabel = prev?.lastMeetingLabel.orEmpty(),
        )
      pcsFlow.value = (listOf(next) + pcsFlow.value.filterNot { it.host == host }).take(5)
    }

    override suspend fun updatePcAlias(host: String, alias: String) {
      pcsFlow.value = pcsFlow.value.map { if (it.host == host) it.copy(alias = alias) else it }
    }

    override suspend fun updatePcMeetingLabel(host: String, meetingLabel: String) {
      pcsFlow.value =
        pcsFlow.value.map { if (it.host == host) it.copy(lastMeetingLabel = meetingLabel) else it }
    }

    override suspend fun forgetPc(host: String) {
      pcsFlow.value = pcsFlow.value.filterNot { it.host == host }
    }

    override suspend fun setKeepScreenOn(enabled: Boolean) {
      keepScreenFlow.value = enabled
    }

    override suspend fun setOnboardingSeen(seen: Boolean) {
      onboardingFlow.value = seen
    }

    override suspend fun setBiometricLockEnabled(enabled: Boolean) {
      biometricFlow.value = enabled
    }

    override suspend fun setLiveNotificationEnabled(enabled: Boolean) {
      liveNotificationFlow.value = enabled
    }

    override suspend fun setAcceptedTermsVersion(version: String) {
      acceptedTermsFlow.value = version
    }
  }

  private class FakeLanProber(
    private val reachableHosts: Set<String> = emptySet(),
    private val activeNetwork: Boolean = true,
  ) : LanProber {
    val probedHosts = mutableListOf<String>()
    override val hasWifiFlow: Flow<Boolean> = MutableStateFlow(activeNetwork)

    override suspend fun isServerReachable(host: String, timeoutMs: Long): Boolean {
      probedHosts += host
      return host in reachableHosts
    }

    override fun hasActiveNetwork(): Boolean = activeNetwork

    override suspend fun checkSessionAndMeeting(
      host: String,
      cookieHeader: String?,
    ): SessionCheckResult =
      if (host in reachableHosts) SessionCheckResult.Unauthorized else SessionCheckResult.Unreachable

    override suspend fun discoverLanPcs(onFound: (String) -> Unit): List<String> = emptyList()
  }

  private class FakeCookieStore : SessionCookieStore {
    override fun getCookieHeader(host: String): String? = null
    override fun clearSessionCookies(host: String) = Unit
  }

  @Test
  fun appNameIsMeetingPanel() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Meeting Panel", appName)
  }

  @Test
  fun onboardingSkipNavigatesOutOfTutorial() {
    var finished = false
    composeTestRule.setContent {
      MeetingPanelTheme {
        OnboardingScreen(reopenedFromHelp = false, onFinish = { finished = true })
      }
    }
    composeTestRule.onNodeWithTag("onboarding_skip_button").assertIsDisplayed().performClick()
    assertTrue(finished)
  }

  @Test
  fun invalidPublicAddressShowsPortugueseErrorOnlyAfterClickWithoutProbing() {
    val prefs = FakePrefsRepository()
    val prober = FakeLanProber(reachableHosts = setOf("192.168.0.10"))
    val viewModel = MainViewModel(prefs, prober, FakeCookieStore())

    composeTestRule.setContent {
      MeetingPanelTheme {
        val state = viewModel.uiState.collectAsStateWithLifecycle().value
        ConnectionScreen(
          uiState = state,
          onTargetChange = viewModel::onTargetInputChange,
          onScanQrClick = viewModel::openQrScanner,
          onPasteLinkClick = viewModel::pasteFromClipboard,
          onDiscoverLanClick = viewModel::discoverLanPcs,
          onDiscoveredHostClick = viewModel::selectDiscoveredHost,
          onConnectClick = { viewModel.connect() },
          onQuickReconnectClick = { viewModel.connect(it) },
          onRunConnectionTestClick = viewModel::runConnectionTest,
          onSavedPcClick = { viewModel.connect(it) },
          onRenamePc = viewModel::renamePc,
          onUnpairPcClick = viewModel::unpairPc,
          onToggleShowIp = viewModel::toggleShowIpInSavedList,
          onHelpClick = viewModel::openOnboardingFromHelp,
        )
      }
    }

    composeTestRule.waitForIdle()
    // performScrollTo antes de assert/click: a altura do conteúdo rolável
    // varia com métricas de fonte/densidade do Robolectric; o assert de
    // exibição continua o mesmo depois de trazer o nó para a viewport.
    composeTestRule.onNodeWithTag("scan_qr_button").performScrollTo().assertIsDisplayed()
    // Endereço manual é revelação progressiva: abrir antes de digitar.
    composeTestRule.onNodeWithTag("manual_address_toggle").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule
      .onNodeWithTag("target_input")
      .performScrollTo()
      .performTextReplacement("8.8.8.8")
    composeTestRule.onNodeWithTag("connection_message").assertDoesNotExist()

    composeTestRule.onNodeWithTag("connect_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("connection_message").performScrollTo().assertIsDisplayed()
    composeTestRule
      .onNodeWithText("Endereço inválido. Use o QR ou um IP privado na rede local (ex.: 192.168.0.10).")
      .assertIsDisplayed()
    assertTrue(prober.probedHosts.isEmpty())
  }

  @Test
  fun deepLinkPairingConnectsAndDoesNotStorePairingToken() {
    val prefs = FakePrefsRepository(initialOnboardingSeen = false)
    val prober = FakeLanProber(reachableHosts = setOf("192.168.0.10"))
    val viewModel = MainViewModel(prefs, prober, FakeCookieStore())

    viewModel.handleDeepLink("meetingpanel://pair?host=192.168.0.10&token=secret_one_time_token")
    ShadowLooper.idleMainLooper()

    val state = viewModel.uiState.value
    assertEquals(
      ShellRoute.RemoteSession(
        url = "http://192.168.0.10:9387/pair?token=secret_one_time_token",
        host = "192.168.0.10",
        isPairing = true,
      ),
      state.route,
    )
    assertEquals(listOf("192.168.0.10"), state.savedPcs.map { it.host })
    assertEquals("192.168.0.10", state.targetInput)
    assertFalse(state.targetInput.contains("secret_one_time_token"))
  }

  @Test
  fun wakeLockTogglePersistsPreference() {
    val prefs = FakePrefsRepository()
    val viewModel = MainViewModel(prefs, FakeLanProber(), FakeCookieStore())

    assertFalse(viewModel.uiState.value.keepScreenOn)
    viewModel.setKeepScreenOn(true)
    ShadowLooper.idleMainLooper()
    assertTrue(viewModel.uiState.value.keepScreenOn)
  }
}
