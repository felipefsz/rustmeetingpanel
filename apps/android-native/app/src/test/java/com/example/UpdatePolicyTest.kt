package com.example

import com.example.core.ALPHA_OFFICIAL_ARTIFACT
import com.example.core.ALPHA_TEST_ARTIFACT
import com.example.core.AlphaArtifactCandidate
import com.example.core.BackAction
import com.example.core.DigestVerdict
import com.example.core.InstalledBuild
import com.example.core.MediaLowerSegment
import com.example.core.SemVer
import com.example.core.ShellTab
import com.example.core.UpdateChannel
import com.example.core.UpdateOffer
import com.example.core.backActionFor
import com.example.core.canInstallNow
import com.example.core.DISMISSED_UPDATE_REOFFER_MS
import com.example.core.AUTO_UPDATE_CHECK_INTERVAL_MS
import com.example.core.isMeetingActiveForUpdate
import com.example.core.shouldReofferDismissedUpdate
import com.example.core.isAutoUpdateCheckDue
import com.example.core.canShowUpdateBanner
import com.example.core.isAllowedDownloadUrl
import com.example.core.isUpdateOffered
import com.example.core.isValidReleaseTag
import com.example.core.parseSha256Digest
import com.example.core.selectAlphaArtifact
import com.example.core.verifyDigest
import com.example.core.webViewNameFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatePolicyTest {

  @Test
  fun semVerOrderingMatchesDesktop() {
    assertTrue(SemVer.parse("2.5.0")!! < SemVer.parse("2.6.0-dev.1")!!)
    assertTrue(SemVer.parse("2.6.0-dev.1")!! < SemVer.parse("2.6.0-dev.2")!!)
    assertTrue(SemVer.parse("2.6.0-dev.2")!! < SemVer.parse("2.6.0")!!)
    assertEquals("2.8.0-dev.1", SemVer.parse("v2.8.0-dev.1").toString())
  }

  @Test
  fun semVerRejectsJunk() {
    assertNull(SemVer.parse("1.2"))
    assertNull(SemVer.parse("v1.1.0-ps1"))
    assertNull(SemVer.parse("2.6.0-dev.0"))
    assertNull(SemVer.parse("2.6.0-dev.01"))
    assertNull(SemVer.parse(""))
    assertNull(SemVer.parse(null))
    assertTrue(isValidReleaseTag("v2.8.0"))
    assertFalse(isValidReleaseTag("2.8.0"))
  }

  @Test
  fun digestParsingFailClosed() {
    val hex = "a".repeat(64)
    assertEquals(hex, parseSha256Digest("sha256:$hex"))
    assertEquals(hex, parseSha256Digest("sha256:${hex.uppercase()}"))
    assertNull(parseSha256Digest("sha256:abc"))
    assertNull(parseSha256Digest(hex))
    assertNull(parseSha256Digest(null))
    assertEquals(DigestVerdict.Ok, verifyDigest(hex, hex))
    assertEquals(DigestVerdict.MissingDigest, verifyDigest(hex, null))
    assertEquals(DigestVerdict.Mismatch, verifyDigest(hex, "b".repeat(64)))
  }

  @Test
  fun downloadHostAllowlist() {
    assertTrue(isAllowedDownloadUrl("https://github.com/felipefsz/rustmeetingpanel/releases/download/v2.8.0/meetingpanel-android.apk"))
    assertTrue(isAllowedDownloadUrl("https://nightly.link/felipefsz/rustmeetingpanel/actions/runs/1/meetingpanel-android-latest.zip"))
    assertTrue(isAllowedDownloadUrl("https://objects.githubusercontent.com/x"))
    assertTrue(isAllowedDownloadUrl("https://abc.blob.core.windows.net/x"))
    assertFalse(isAllowedDownloadUrl("http://github.com/x"))
    assertFalse(isAllowedDownloadUrl("https://evil.example.com/x"))
    assertFalse(isAllowedDownloadUrl("https://github.com.evil.com/x"))
    assertFalse(isAllowedDownloadUrl(null))
    // Adversariais: credencial embutida, porta, ponto final, label vazio,
    // sufixo disfarçado, barra invertida, esquema trocado.
    assertFalse(isAllowedDownloadUrl("https://github.com@evil.com/x"))
    assertFalse(isAllowedDownloadUrl("https://user:pass@github.com/x"))
    assertFalse(isAllowedDownloadUrl("https://github.com:8443/x"))
    assertTrue(isAllowedDownloadUrl("https://github.com:443/x"))
    assertFalse(isAllowedDownloadUrl("https://github.com./x"))
    assertFalse(isAllowedDownloadUrl("https://.githubusercontent.com/x"))
    assertFalse(isAllowedDownloadUrl("https://a..githubusercontent.com/x"))
    assertFalse(isAllowedDownloadUrl("https://objects.githubusercontent.com.evil.com/x"))
    assertFalse(isAllowedDownloadUrl("https://evilgithub.com/x"))
    assertFalse(isAllowedDownloadUrl("https://github.com\\@evil.com/x"))
    assertFalse(isAllowedDownloadUrl("https://github_com/x"))
    assertFalse(isAllowedDownloadUrl("https://xn--github-9ta.com/x"))
    assertFalse(isAllowedDownloadUrl("javascript://github.com/x"))
    assertFalse(isAllowedDownloadUrl("//github.com/x"))
    assertTrue(isAllowedDownloadUrl("HTTPS://GITHUB.COM/x"))
    assertTrue(isAllowedDownloadUrl("https://release-assets.githubusercontent.com/x?sig=1"))
  }

  private fun offer(channel: UpdateChannel, version: String, runId: Long? = null) =
    UpdateOffer(
      channel = channel,
      version = version,
      downloadUrl = "https://github.com/x",
      sizeBytes = 1L,
      sha256Hex = "a".repeat(64),
      runId = runId,
    )

  @Test
  fun stableChannelOffersOnlyNewerNoDowngrade() {
    val stableInstall = InstalledBuild("2.7.0", UpdateChannel.STABLE)
    assertTrue(isUpdateOffered(offer(UpdateChannel.STABLE, "2.8.0"), UpdateChannel.STABLE, stableInstall))
    assertFalse(isUpdateOffered(offer(UpdateChannel.STABLE, "2.7.0"), UpdateChannel.STABLE, stableInstall))
    val alphaInstall = InstalledBuild("2.8.0", UpdateChannel.ALPHA, runId = 99L)
    // Sem oferta de downgrade/igual: Android recusaria o versionCode menor.
    assertFalse(isUpdateOffered(offer(UpdateChannel.STABLE, "2.7.0"), UpdateChannel.STABLE, alphaInstall))
    assertFalse(isUpdateOffered(offer(UpdateChannel.STABLE, "2.8.0"), UpdateChannel.STABLE, alphaInstall))
    // Volta acontece na próxima estável maior.
    assertTrue(isUpdateOffered(offer(UpdateChannel.STABLE, "2.9.0"), UpdateChannel.STABLE, alphaInstall))
  }

  @Test
  fun devAndAlphaRules() {
    val stableInstall = InstalledBuild("2.7.0", UpdateChannel.STABLE)
    assertTrue(isUpdateOffered(offer(UpdateChannel.DEV, "2.8.0-dev.1"), UpdateChannel.DEV, stableInstall))
    assertFalse(isUpdateOffered(offer(UpdateChannel.DEV, "2.7.0-dev.9"), UpdateChannel.DEV, stableInstall))
    // Alpha: vindo de release oferece; run maior oferece; mesmo run não.
    assertTrue(isUpdateOffered(offer(UpdateChannel.ALPHA, "", runId = 10L), UpdateChannel.ALPHA, stableInstall))
    val alphaInstall = InstalledBuild("2.8.0", UpdateChannel.ALPHA, runId = 10L, commitSha = "abc1234")
    assertFalse(isUpdateOffered(offer(UpdateChannel.ALPHA, "", runId = 10L), UpdateChannel.ALPHA, alphaInstall))
    assertTrue(isUpdateOffered(offer(UpdateChannel.ALPHA, "", runId = 11L), UpdateChannel.ALPHA, alphaInstall))
    assertFalse(isUpdateOffered(offer(UpdateChannel.ALPHA, "", runId = 9L), UpdateChannel.ALPHA, alphaInstall))
  }

  @Test
  fun alphaArtifactOfficialWinsAndTestIsFallback() {
    val digest = "sha256:" + "a".repeat(64)
    val test = AlphaArtifactCandidate(ALPHA_TEST_ARTIFACT, 10L, digest = digest)
    val official = AlphaArtifactCandidate(ALPHA_OFFICIAL_ARTIFACT, 10L, digest = digest)
    assertEquals(official, selectAlphaArtifact(listOf(test, official)))
    assertEquals(test, selectAlphaArtifact(listOf(test)))
    assertNull(selectAlphaArtifact(listOf(test.copy(expired = true))))
    assertNull(selectAlphaArtifact(listOf(official.copy(sizeBytes = 0L))))
    assertNull(selectAlphaArtifact(listOf(AlphaArtifactCandidate("outro", 10L, digest = digest))))
    assertNull(selectAlphaArtifact(listOf(test.copy(digest = null))))
  }

  @Test
  fun meetingGateFailClosed() {
    assertTrue(canInstallNow(false))
    assertFalse(canInstallNow(true))
    assertFalse(canInstallNow(null))
    val o = offer(UpdateChannel.STABLE, "2.8.0")
    assertTrue(canShowUpdateBanner(false, "", o))
    assertFalse(canShowUpdateBanner(true, "", o))
    assertFalse(canShowUpdateBanner(null, "", o))
    assertFalse(canShowUpdateBanner(false, o.identity, o))
    assertFalse(canShowUpdateBanner(false, "", null))
  }

  @Test
  fun autoCheckCadenceAndReoffer() {
    val now = 1_000_000_000_000L
    assertTrue(isAutoUpdateCheckDue(0L, now))
    assertFalse(isAutoUpdateCheckDue(now - AUTO_UPDATE_CHECK_INTERVAL_MS + 1, now))
    assertTrue(isAutoUpdateCheckDue(now - AUTO_UPDATE_CHECK_INTERVAL_MS, now))
    assertTrue(isAutoUpdateCheckDue(now - 3 * AUTO_UPDATE_CHECK_INTERVAL_MS, now))
    // "Depois" reaparece em 3 dias; dispensa antiga sem data reoferece 1x.
    assertTrue(shouldReofferDismissedUpdate(0L, now))
    assertFalse(shouldReofferDismissedUpdate(now - DISMISSED_UPDATE_REOFFER_MS + 1, now))
    assertTrue(shouldReofferDismissedUpdate(now - DISMISSED_UPDATE_REOFFER_MS, now))
  }

  @Test
  fun meetingActiveForUpdateGate() {
    assertFalse(isMeetingActiveForUpdate("idle", timerRunning = false))
    assertFalse(isMeetingActiveForUpdate("complete", timerRunning = false))
    assertFalse(isMeetingActiveForUpdate(null, timerRunning = false))
    assertTrue(isMeetingActiveForUpdate("running", timerRunning = false))
    assertTrue(isMeetingActiveForUpdate("paused", timerRunning = false))
    assertTrue(isMeetingActiveForUpdate("waiting", timerRunning = false))
    assertTrue(isMeetingActiveForUpdate("idle", timerRunning = true))
    assertTrue(isMeetingActiveForUpdate("fase-nova", timerRunning = false))
  }

  @Test
  fun shellTabsAndBack() {
    assertEquals("home", webViewNameFor(ShellTab.HOME, MediaLowerSegment.MEDIA))
    assertEquals("parts", webViewNameFor(ShellTab.PARTS, MediaLowerSegment.MEDIA))
    assertEquals("media", webViewNameFor(ShellTab.MEDIA_LOWER, MediaLowerSegment.MEDIA))
    assertEquals("more", webViewNameFor(ShellTab.MEDIA_LOWER, MediaLowerSegment.LOWER))
    assertNull(webViewNameFor(ShellTab.MORE, MediaLowerSegment.MEDIA))
    assertEquals(BackAction.CLOSE_MORE, backActionFor(ShellTab.MORE, webCanGoBack = true))
    assertEquals(BackAction.GO_HOME, backActionFor(ShellTab.PARTS, webCanGoBack = true))
    assertEquals(BackAction.WEB_BACK, backActionFor(ShellTab.HOME, webCanGoBack = true))
    assertEquals(BackAction.MINIMIZE, backActionFor(ShellTab.HOME, webCanGoBack = false))
  }
}
