package com.example

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.example.core.RemoteState
import com.example.data.DeviceStorage
import com.example.ui.applyLocalPreviewAction
import com.example.ui.withStoredAppLanguage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Bloco 37 — integração do bloco 1 do AI Studio (higiene/deps):
 * otimista completo das 24 chaves, mirror de idioma semeado e
 * backup desligado. Sem função nova.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AiStudioBlock1Test {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun baseState(): RemoteState =
    RemoteState.parse(
      """{
        "settings": {
          "coverDisplayMode": "cover-yeartext",
          "coverYearTextEnabled": true,
          "coverYearTextDelaySeconds": 10,
          "lowerThirdTwoLayout": "content",
          "timelineTimerStepEnabled": true,
          "timelineOpeningSeconds": 300,
          "openingCommentsSeconds": 60,
          "closingCommentsSeconds": 180,
          "timelinePacingToleranceSeconds": 30,
          "timelinePacingWarningSeconds": 120,
          "qrPartIds": ["p1", "p2"]
        }
      }"""
    )

  @Test
  fun appliesAllRemoteLiveSettingsOptimistically() {
    val body =
      JSONObject().put(
        "settings",
        JSONObject()
          .put("coverDisplayMode", "yeartext")
          .put("coverYearTextEnabled", false)
          .put("coverYearTextDelaySeconds", 25)
          .put("lowerThirdTwoLayout", "grid")
          .put("timelineTimerStepEnabled", false)
          .put("timelineOpeningSeconds", 420)
          .put("openingCommentsSeconds", 90)
          .put("closingCommentsSeconds", 240)
          .put("timelinePacingToleranceSeconds", 45)
          .put("timelinePacingWarningSeconds", 180)
          .put("qrPartIds", JSONArray(listOf("p3"))),
      )

    val updated = applyLocalPreviewAction(baseState(), "/api/settings", body).settings

    assertEquals("yeartext", updated.coverDisplayMode)
    assertFalse(updated.coverYearTextEnabled)
    assertEquals(25, updated.coverYearTextDelaySeconds)
    assertEquals("grid", updated.lowerThirdTwoLayout)
    assertFalse(updated.timelineTimerStepEnabled)
    assertEquals(420, updated.timelineOpeningSeconds)
    assertEquals(90, updated.openingCommentsSeconds)
    assertEquals(240, updated.closingCommentsSeconds)
    assertEquals(45, updated.timelinePacingToleranceSeconds)
    assertEquals(180, updated.timelinePacingWarningSeconds)
    assertEquals(listOf("p3"), updated.qrPartIds)
  }

  @Test
  fun emptyQrPartIdsClearsListWhileMissingKeysPreserveValues() {
    val cleared =
      applyLocalPreviewAction(
        baseState(),
        "/api/settings",
        JSONObject().put("settings", JSONObject().put("qrPartIds", JSONArray())),
      ).settings
    assertTrue(cleared.qrPartIds.isEmpty())
    assertEquals("cover-yeartext", cleared.coverDisplayMode)
    assertTrue(cleared.coverYearTextEnabled)
    assertEquals(300, cleared.timelineOpeningSeconds)
    assertEquals(120, cleared.timelinePacingWarningSeconds)
  }

  @Test
  fun languageMirrorSeedsFromDataStoreAndRejectsInvalid() = runBlocking {
    val storage = DeviceStorage(rule.activity)
    storage.setLanguageChoice("en")
    assertEquals("en", storage.languageChoiceSync())

    // Simula aparelho que já tinha idioma salvo antes do mirror:
    // apaga o espelho e a 1ª leitura do DataStore semeia de novo.
    rule.activity
      .getSharedPreferences("meetingpanel_ui_mirror", Context.MODE_PRIVATE)
      .edit().remove("language_choice").commit()
    assertNull(storage.languageChoiceSync())
    assertEquals("en", storage.languageChoice.first())
    assertEquals("en", storage.languageChoiceSync())

    val localized = rule.activity.withStoredAppLanguage().resources.configuration.locales[0].language
    assertEquals("en", localized)

    storage.setLanguageChoice("fr")
    storage.mirrorLanguageChoice("invalid")
    assertEquals("en", storage.languageChoiceSync())

    storage.setLanguageChoice("system")
    assertEquals("system", storage.languageChoiceSync())
  }

  @Test
  fun applicationManifestDisablesAutoBackup() {
    val appInfo = rule.activity.applicationInfo
    val allowBackup = (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP) != 0
    assertFalse("allowBackup deve permanecer desativado", allowBackup)
  }
}
