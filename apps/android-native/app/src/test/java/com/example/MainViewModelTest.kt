package com.example

import com.example.core.Legal
import com.example.data.DevicePrefsRepository
import com.example.data.SavedPc
import com.example.network.CalendarInfo
import com.example.network.LanProber
import com.example.network.MeetingContentClient
import com.example.network.PreflightCheckItem
import com.example.network.PreflightFetchResult
import com.example.network.PreflightReport
import com.example.network.SessionCheckResult
import com.example.network.SessionCookieStore
import com.example.system.ShortcutSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {

  private val dispatcher = StandardTestDispatcher()

  private class FakePrefsRepository(
    initialPcs: List<SavedPc> = emptyList(),
    initialOnboardingSeen: Boolean = true,
    // Padrão: usuário que já aceitou os termos atuais (bloco 34); o
    // teste de primeira abertura passa "" p/ exercitar o gate.
    initialAcceptedTermsVersion: String = Legal.TERMS_VERSION,
  ) : DevicePrefsRepository {
    private val pcsFlow = MutableStateFlow(initialPcs)
    private val keepScreenFlow = MutableStateFlow(false)
    private val onboardingFlow = MutableStateFlow(initialOnboardingSeen)
    private val biometricFlow = MutableStateFlow(false)
    private val liveNotificationFlow = MutableStateFlow(false)
    private val acceptedTermsFlow = MutableStateFlow(initialAcceptedTermsVersion)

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
      pcsFlow.value =
        pcsFlow.value.map { if (it.host == host) it.copy(alias = alias.trim()) else it }
    }

    override suspend fun updatePcMeetingLabel(host: String, meetingLabel: String) {
      pcsFlow.value =
        pcsFlow.value.map {
          if (it.host == host) it.copy(lastMeetingLabel = meetingLabel.trim()) else it
        }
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

  private class FakeMeetingContentClient(
    private val response: PreflightFetchResult = PreflightFetchResult.Unreachable,
  ) : MeetingContentClient {
    var calls = 0
    override suspend fun fetchPreflightAndCalendar(
      host: String,
      cookieHeader: String?,
    ): PreflightFetchResult {
      calls += 1
      return response
    }
  }

  private class FakeShortcutSync : ShortcutSync {
    val syncedSnapshots = mutableListOf<List<SavedPc>>()
    override fun syncShortcuts(savedPcs: List<SavedPc>) {
      syncedSnapshots += savedPcs
    }
  }

  private class FakeLanProber(
    private val reachableHosts: Set<String> = emptySet(),
    private val activeNetwork: Boolean = true,
    private val sessionResults: Map<String, SessionCheckResult> = emptyMap(),
    private val discoveredIps: List<String> = emptyList(),
  ) : LanProber {
    val probedHosts = mutableListOf<String>()
    var discoverCalls = 0
    val wifiStateFlow = MutableStateFlow(activeNetwork)

    override val hasWifiFlow: Flow<Boolean> = wifiStateFlow

    override suspend fun isServerReachable(host: String, timeoutMs: Long): Boolean {
      probedHosts += host
      return host in reachableHosts
    }

    override fun hasActiveNetwork(): Boolean = wifiStateFlow.value

    override suspend fun checkSessionAndMeeting(
      host: String,
      cookieHeader: String?,
    ): SessionCheckResult {
      if (host !in reachableHosts) return SessionCheckResult.Unreachable
      return sessionResults[host] ?: SessionCheckResult.Unauthorized
    }

    override suspend fun discoverLanPcs(onFound: (String) -> Unit): List<String> {
      discoverCalls += 1
      discoveredIps.forEach(onFound)
      return discoveredIps
    }
  }

  private class FakeSessionCookieStore(
    initialCookies: Map<String, String> = emptyMap(),
  ) : SessionCookieStore {
    val cookies = initialCookies.toMutableMap()
    val clearedHosts = mutableListOf<String>()

    override fun getCookieHeader(host: String): String? = cookies[host]

    override fun clearSessionCookies(host: String) {
      clearedHosts += host
      cookies.remove(host)
    }
  }

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun firstLaunchShowsOnboardingAndCompletingTransitionsToConnect() = runTest {
    val prefs =
      FakePrefsRepository(initialOnboardingSeen = false, initialAcceptedTermsVersion = "")
    val vm = MainViewModel(prefs, FakeLanProber(), FakeSessionCookieStore())
    advanceUntilIdle()

    // Bloco 34: termos primeiro; aceitando, cai no onboarding.
    assertTrue(vm.uiState.value.onboardingReady)
    assertEquals(ShellRoute.LegalGate(firstRun = true), vm.uiState.value.route)

    vm.acceptLegalTerms()
    advanceUntilIdle()
    assertEquals(ShellRoute.Onboarding(reopenedFromHelp = false), vm.uiState.value.route)

    vm.completeOnboarding()
    advanceUntilIdle()

    assertEquals(ShellRoute.Connect, vm.uiState.value.route)
    assertTrue(vm.uiState.value.onboardingSeen)

    vm.openOnboardingFromHelp()
    assertEquals(ShellRoute.Onboarding(reopenedFromHelp = true), vm.uiState.value.route)
  }

  @Test
  fun deepLinkSkipsOnboardingAndNeverStoresPairingToken() = runTest {
    val prefs = FakePrefsRepository(initialOnboardingSeen = false)
    val prober = FakeLanProber(reachableHosts = setOf("192.168.0.10"))
    val vm = MainViewModel(prefs, prober, FakeSessionCookieStore())

    vm.handleDeepLink("meetingpanel://pair?host=192.168.0.10&token=one_time_secret")
    advanceUntilIdle()

    assertEquals(
      ShellRoute.RemoteSession(
        url = "http://192.168.0.10:9387/pair?token=one_time_secret",
        host = "192.168.0.10",
        isPairing = true,
      ),
      vm.uiState.value.route,
    )
    assertEquals(listOf("192.168.0.10"), vm.uiState.value.savedPcs.map { it.host })
    assertEquals("192.168.0.10", vm.uiState.value.targetInput)
    assertFalse(vm.uiState.value.targetInput.contains("one_time_secret"))
    assertNull(vm.uiState.value.feedback)
  }

  @Test
  fun invalidAddressErrorAppearsOnlyAfterTappingConnect() = runTest {
    val prefs = FakePrefsRepository()
    val prober = FakeLanProber(reachableHosts = setOf("192.168.0.10"))
    val vm = MainViewModel(prefs, prober, FakeSessionCookieStore())
    advanceUntilIdle()

    vm.onTargetInputChange("8.8.8.8")
    assertNull(vm.uiState.value.feedback)

    vm.connect()
    advanceUntilIdle()

    assertEquals(ShellRoute.Connect, vm.uiState.value.route)
    assertEquals(R.string.err_invalid_target, vm.uiState.value.feedback?.messageRes)
    assertTrue(vm.uiState.value.feedback?.isError == true)
    assertTrue(prober.probedHosts.isEmpty())
  }

  @Test
  fun pasteFromClipboardValidatesAndHandlesPairingOrEmpty() = runTest {
    val prefs = FakePrefsRepository()
    val prober = FakeLanProber(reachableHosts = setOf("192.168.0.15"))
    val vm = MainViewModel(prefs, prober, FakeSessionCookieStore())
    advanceUntilIdle()

    vm.pasteFromClipboard("   ")
    assertEquals(R.string.err_clipboard_empty, vm.uiState.value.feedback?.messageRes)

    vm.pasteFromClipboard("https://evil.example/pair?token=abc")
    assertEquals(R.string.err_invalid_target, vm.uiState.value.feedback?.messageRes)

    vm.pasteFromClipboard("http://192.168.0.15:9387/pair?token=clip_tok")
    advanceUntilIdle()
    assertEquals(
      ShellRoute.RemoteSession(
        url = "http://192.168.0.15:9387/pair?token=clip_tok",
        host = "192.168.0.15",
        isPairing = true,
      ),
      vm.uiState.value.route,
    )
    assertFalse(vm.uiState.value.targetInput.contains("clip_tok"))
  }

  @Test
  fun explicitLanDiscoveryDoesNotRunAutomaticallyAndPopulatesResultsOnDemand() = runTest {
    val prefs = FakePrefsRepository()
    val prober = FakeLanProber(discoveredIps = listOf("192.168.0.21", "192.168.0.45"))
    val vm = MainViewModel(prefs, prober, FakeSessionCookieStore())
    advanceUntilIdle()

    assertEquals(0, prober.discoverCalls)

    vm.discoverLanPcs()
    advanceUntilIdle()

    assertEquals(1, prober.discoverCalls)
    assertEquals(listOf("192.168.0.21", "192.168.0.45"), vm.uiState.value.discoveredHosts)

    vm.selectDiscoveredHost("192.168.0.21")
    assertEquals("192.168.0.21", vm.uiState.value.targetInput)
  }

  @Test
  fun threeStepConnectionTestVerifiesWifiPcSessionAndSavesMeetingLabel() = runTest {
    val prefs = FakePrefsRepository(listOf(SavedPc("192.168.0.10", 123L, alias = "Salão")))
    val prober =
      FakeLanProber(
        reachableHosts = setOf("192.168.0.10"),
        sessionResults =
          mapOf("192.168.0.10" to SessionCheckResult.Valid("14-20 DE DEZEMBRO · Vida Cristã")),
      )
    val cookies = FakeSessionCookieStore(mapOf("192.168.0.10" to "meetingpanel_session=ok"))
    val vm = MainViewModel(prefs, prober, cookies)
    advanceUntilIdle()

    assertEquals("192.168.0.10", vm.uiState.value.quickReconnectPc?.host)

    vm.runConnectionTest()
    advanceUntilIdle()

    val testState = vm.uiState.value.connectionTest
    assertEquals(StepStatus.PASSED, testState.wifiStatus)
    assertEquals(StepStatus.PASSED, testState.pcStatus)
    assertEquals(StepStatus.PASSED, testState.sessionStatus)
    assertEquals(true, testState.sessionValid)
    assertEquals(
      "14-20 DE DEZEMBRO · Vida Cristã",
      vm.uiState.value.savedPcs.first().lastMeetingLabel,
    )
  }

  @Test
  fun connectionTestFlagsExpiredSessionWithoutBlockingPcReachability() = runTest {
    val prefs = FakePrefsRepository(listOf(SavedPc("192.168.0.10", 123L)))
    val prober =
      FakeLanProber(
        reachableHosts = setOf("192.168.0.10"),
        sessionResults = mapOf("192.168.0.10" to SessionCheckResult.Unauthorized),
      )
    val vm = MainViewModel(prefs, prober, FakeSessionCookieStore())
    advanceUntilIdle()

    vm.runConnectionTest()
    advanceUntilIdle()

    val testState = vm.uiState.value.connectionTest
    assertEquals(StepStatus.PASSED, testState.wifiStatus)
    assertEquals(StepStatus.PASSED, testState.pcStatus)
    assertEquals(StepStatus.FAILED, testState.sessionStatus)
    assertEquals(false, testState.sessionValid)
  }

  @Test
  fun renameAndUnpairClearLocalCookiesAndSavedPc() = runTest {
    val prefs = FakePrefsRepository(listOf(SavedPc("192.168.0.10", 123L)))
    val prober = FakeLanProber(reachableHosts = setOf("192.168.0.10"))
    val cookies = FakeSessionCookieStore(mapOf("192.168.0.10" to "meetingpanel_session=abc"))
    val vm = MainViewModel(prefs, prober, cookies)
    advanceUntilIdle()

    vm.renamePc("192.168.0.10", "Salão Principal")
    advanceUntilIdle()
    assertEquals("Salão Principal", vm.uiState.value.savedPcs.first().alias)

    vm.unpairPc("192.168.0.10")
    advanceUntilIdle()

    assertTrue(vm.uiState.value.savedPcs.isEmpty())
    assertEquals(listOf("192.168.0.10"), cookies.clearedHosts)
    assertFalse(cookies.cookies.containsKey("192.168.0.10"))
    assertEquals("", vm.uiState.value.targetInput)
  }

  @Test
  fun unreachablePcShowsOfflineMessageDistinguishingWifiVsPc() = runTest {
    val vmNoPc =
      MainViewModel(FakePrefsRepository(), FakeLanProber(activeNetwork = true), FakeSessionCookieStore())
    advanceUntilIdle()
    vmNoPc.connect("192.168.0.22")
    advanceUntilIdle()
    assertEquals(R.string.err_pc_unreachable, vmNoPc.uiState.value.feedback?.messageRes)

    val vmNoWifi =
      MainViewModel(FakePrefsRepository(), FakeLanProber(activeNetwork = false), FakeSessionCookieStore())
    advanceUntilIdle()
    vmNoWifi.connect("192.168.0.22")
    advanceUntilIdle()
    assertEquals(R.string.err_no_wifi, vmNoWifi.uiState.value.feedback?.messageRes)
  }

  @Test
  fun selectingPreflightTabLoadsChecklistAndCalendarFromPc() = runTest {
    val prefs = FakePrefsRepository(listOf(SavedPc("192.168.0.10", 123L, alias = "Salão")))
    val contentClient =
      FakeMeetingContentClient(
        PreflightFetchResult.Loaded(
          host = "192.168.0.10",
          preflight =
            PreflightReport(
              ok = true,
              checks = listOf(PreflightCheckItem(id = "meeting", status = "ok", label = "Reunião")),
            ),
          calendar = CalendarInfo(memorialDate = "2026-04-02", memorialDays = 5L),
        )
      )
    val vm =
      MainViewModel(
        prefs = prefs,
        lanProber = FakeLanProber(reachableHosts = setOf("192.168.0.10")),
        cookieStore = FakeSessionCookieStore(mapOf("192.168.0.10" to "meetingpanel_session=ok")),
        meetingContentClient = contentClient,
      )
    advanceUntilIdle()

    vm.selectHomeTab(HomeTab.PREFLIGHT)
    advanceUntilIdle()

    assertEquals(HomeTab.PREFLIGHT, vm.uiState.value.activeHomeTab)
    assertEquals(1, contentClient.calls)
    val loaded = vm.uiState.value.preflightState as PreflightUiState.Loaded
    assertEquals("192.168.0.10", loaded.host)
    assertEquals(1, loaded.preflight?.checks?.size)
    assertEquals(5L, loaded.calendar?.memorialDays)
  }

  @Test
  fun preflightUnauthorizedPromptsPairingAndSyncsShortcutsOnSaveRenameUnpair() = runTest {
    val prefs = FakePrefsRepository()
    val shortcuts = FakeShortcutSync()
    val contentClient = FakeMeetingContentClient(PreflightFetchResult.Unauthorized)
    val prober = FakeLanProber(reachableHosts = setOf("192.168.0.10"))
    val vm = MainViewModel(prefs, prober, FakeSessionCookieStore(), contentClient, shortcuts)
    advanceUntilIdle()

    vm.connect("192.168.0.10")
    advanceUntilIdle()
    vm.returnToConnect()
    vm.renamePc("192.168.0.10", "Salão")
    advanceUntilIdle()

    assertTrue(shortcuts.syncedSnapshots.any { list -> list.any { it.alias == "Salão" } })

    vm.refreshPreflight("192.168.0.10")
    advanceUntilIdle()
    assertEquals(PreflightUiState.NeedsPairing("192.168.0.10"), vm.uiState.value.preflightState)
  }

  @Test
  fun biometricAndLiveNotificationPreferencesAndQrShortcutWork() = runTest {
    val prefs = FakePrefsRepository(initialOnboardingSeen = false)
    val vm = MainViewModel(prefs, FakeLanProber(), FakeSessionCookieStore())
    advanceUntilIdle()

    vm.setBiometricLockEnabled(true)
    vm.setLiveNotificationEnabled(true)
    advanceUntilIdle()
    assertTrue(vm.uiState.value.biometricLockEnabled)
    assertTrue(vm.uiState.value.liveNotificationEnabled)

    vm.handleOpenQrShortcut()
    assertEquals(ShellRoute.QrScanner, vm.uiState.value.route)
  }
}
