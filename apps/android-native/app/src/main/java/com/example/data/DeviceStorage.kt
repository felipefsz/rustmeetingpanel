package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.network.TargetResolver
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

private val Context.meetingPanelDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "meeting_panel_prefs")

data class SavedPc(
  val host: String,
  val lastUsedEpochMs: Long,
  val alias: String = "",
  val lastMeetingLabel: String = "",
)

interface DevicePrefsRepository {
  val savedPcs: Flow<List<SavedPc>>
  val keepScreenOn: Flow<Boolean>
  val onboardingSeen: Flow<Boolean>
  val biometricLockEnabled: Flow<Boolean>
  val liveNotificationEnabled: Flow<Boolean>
  suspend fun savePc(host: String, nowEpochMs: Long = System.currentTimeMillis())
  suspend fun updatePcAlias(host: String, alias: String)
  suspend fun updatePcMeetingLabel(host: String, meetingLabel: String)
  suspend fun forgetPc(host: String)
  suspend fun setKeepScreenOn(enabled: Boolean)
  suspend fun setOnboardingSeen(seen: Boolean)
  suspend fun setBiometricLockEnabled(enabled: Boolean)
  suspend fun setLiveNotificationEnabled(enabled: Boolean)

  // Self-update + shell (defaults p/ fakes de teste não quebrarem).
  val updateChannelId: Flow<String>
    get() = flowOf("stable")
  val updateWifiOnly: Flow<Boolean>
    get() = flowOf(true)
  val reduceTransparency: Flow<Boolean>
    get() = flowOf(false)
  val dismissedUpdateIdentity: Flow<String>
    get() = flowOf("")
  val dismissedUpdateAtEpochMs: Flow<Long>
    get() = flowOf(0L)
  val lastUpdateCheckEpochMs: Flow<Long>
    get() = flowOf(0L)

  suspend fun setUpdateChannelId(id: String) = Unit

  suspend fun setUpdateWifiOnly(enabled: Boolean) = Unit

  suspend fun setReduceTransparency(enabled: Boolean) = Unit

  suspend fun setDismissedUpdateIdentity(identity: String) = Unit

  suspend fun setDismissedUpdateAtEpochMs(epochMs: Long) = Unit

  suspend fun setLastUpdateCheckEpochMs(epochMs: Long) = Unit

  /** Tema do aparelho: "system" | "light" | "dark" (sincroniza com o /remote). */
  val themeChoice: Flow<String>
    get() = flowOf("system")

  suspend fun setThemeChoice(choice: String) = Unit

  /** Versão dos termos aceita (bloco 34); "" = nunca aceitou. */
  val acceptedTermsVersion: Flow<String>
    get() = flowOf("")

  suspend fun setAcceptedTermsVersion(version: String) = Unit

  /** Idioma do app: "system" | "pt" | "en" (persistido no aparelho). */
  val languageChoice: Flow<String>
    get() = flowOf("system")

  suspend fun setLanguageChoice(choice: String) = Unit

  /** Filtro de status do Histórico e ritmo (preferência local, sem tokens). */
  val historyStatusFilter: Flow<String>
    get() = flowOf("ALL")

  suspend fun setHistoryStatusFilter(filterName: String) = Unit

  /** Vibrar ao zerar o temporizador (opt-in, desligado por padrão). */
  val vibrateOnTimerEnd: Flow<Boolean>
    get() = flowOf(false)

  suspend fun setVibrateOnTimerEnd(enabled: Boolean) = Unit

  /** Botões físicos de volume p/ partes (opt-in, desligado por padrão). */
  val volumeKeysPartNav: Flow<Boolean>
    get() = flowOf(false)

  suspend fun setVolumeKeysPartNav(enabled: Boolean) = Unit
}

/**
 * Armazena apenas os últimos IPs privados validados (máx. 5), apelidos locais,
 * última semana vista, preferência de tela acesa, biometria opt-in, notificação
 * ao vivo e estado do tutorial. Nenhum token de pareamento ou sessão é gravado aqui.
 */
class DeviceStorage(private val context: Context) : DevicePrefsRepository {

  private object Keys {
    val SAVED_PCS = stringPreferencesKey("saved_pcs_v1")
    val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
    val ONBOARDING_SEEN = booleanPreferencesKey("onboarding_seen_v1")
    val BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock_v1")
    val LIVE_NOTIFICATION = booleanPreferencesKey("live_notification_v1")
    val UPDATE_CHANNEL = stringPreferencesKey("update_channel_v1")
    val UPDATE_WIFI_ONLY = booleanPreferencesKey("update_wifi_only_v1")
    val REDUCE_TRANSPARENCY = booleanPreferencesKey("reduce_transparency_v1")
    val DISMISSED_UPDATE = stringPreferencesKey("dismissed_update_v1")
    val DISMISSED_UPDATE_AT = longPreferencesKey("dismissed_update_at_v1")
    val LAST_UPDATE_CHECK = longPreferencesKey("last_update_check_v1")
    val THEME_CHOICE = stringPreferencesKey("theme_choice_v1")
    val LANGUAGE_CHOICE = stringPreferencesKey("language_choice_v1")
    val ACCEPTED_TERMS_VERSION = stringPreferencesKey("accepted_terms_version_v1")
    val HISTORY_STATUS_FILTER = stringPreferencesKey("history_status_filter_v1")
    val VIBRATE_ON_TIMER_END = booleanPreferencesKey("vibrate_on_timer_end_v1")
    val VOLUME_KEYS_PART_NAV = booleanPreferencesKey("volume_keys_part_nav_v1")
  }

  override val savedPcs: Flow<List<SavedPc>> =
    context.meetingPanelDataStore.data.map { prefs -> decodePcs(prefs[Keys.SAVED_PCS].orEmpty()) }

  override val keepScreenOn: Flow<Boolean> =
    context.meetingPanelDataStore.data.map { prefs -> prefs[Keys.KEEP_SCREEN_ON] ?: false }

  override val onboardingSeen: Flow<Boolean> =
    context.meetingPanelDataStore.data.map { prefs -> prefs[Keys.ONBOARDING_SEEN] ?: false }

  override val biometricLockEnabled: Flow<Boolean> =
    context.meetingPanelDataStore.data.map { prefs -> prefs[Keys.BIOMETRIC_LOCK] ?: false }

  override val liveNotificationEnabled: Flow<Boolean> =
    context.meetingPanelDataStore.data.map { prefs -> prefs[Keys.LIVE_NOTIFICATION] ?: false }

  override suspend fun savePc(host: String, nowEpochMs: Long) {
    val normalized = host.trim()
    if (!TargetResolver.isPrivateIpv4(normalized)) return
    context.meetingPanelDataStore.edit { prefs ->
      val currentList = decodePcs(prefs[Keys.SAVED_PCS].orEmpty())
      val previous = currentList.firstOrNull { it.host == normalized }
      val nextEntry =
        SavedPc(
          host = normalized,
          lastUsedEpochMs = nowEpochMs,
          alias = previous?.alias.orEmpty(),
          lastMeetingLabel = previous?.lastMeetingLabel.orEmpty(),
        )
      val existing = currentList.filterNot { it.host == normalized }
      val updated = (listOf(nextEntry) + existing).take(MAX_SAVED_PCS)
      prefs[Keys.SAVED_PCS] = encodePcs(updated)
    }
  }

  override suspend fun updatePcAlias(host: String, alias: String) {
    val normalizedHost = host.trim()
    if (!TargetResolver.isPrivateIpv4(normalizedHost)) return
    val cleanAlias = sanitizeLabel(alias, MAX_ALIAS_LENGTH)
    context.meetingPanelDataStore.edit { prefs ->
      val currentList = decodePcs(prefs[Keys.SAVED_PCS].orEmpty())
      val updated =
        currentList.map { pc ->
          if (pc.host == normalizedHost) pc.copy(alias = cleanAlias) else pc
        }
      prefs[Keys.SAVED_PCS] = encodePcs(updated)
    }
  }

  override suspend fun updatePcMeetingLabel(host: String, meetingLabel: String) {
    val normalizedHost = host.trim()
    if (!TargetResolver.isPrivateIpv4(normalizedHost)) return
    val cleanLabel = sanitizeLabel(meetingLabel, MAX_MEETING_LENGTH)
    context.meetingPanelDataStore.edit { prefs ->
      val currentList = decodePcs(prefs[Keys.SAVED_PCS].orEmpty())
      val updated =
        currentList.map { pc ->
          if (pc.host == normalizedHost) pc.copy(lastMeetingLabel = cleanLabel) else pc
        }
      prefs[Keys.SAVED_PCS] = encodePcs(updated)
    }
  }

  override suspend fun forgetPc(host: String) {
    val normalized = host.trim()
    context.meetingPanelDataStore.edit { prefs ->
      val updated = decodePcs(prefs[Keys.SAVED_PCS].orEmpty()).filterNot { it.host == normalized }
      prefs[Keys.SAVED_PCS] = encodePcs(updated)
    }
  }

  override suspend fun setKeepScreenOn(enabled: Boolean) {
    context.meetingPanelDataStore.edit { prefs -> prefs[Keys.KEEP_SCREEN_ON] = enabled }
  }

  override suspend fun setOnboardingSeen(seen: Boolean) {
    context.meetingPanelDataStore.edit { prefs -> prefs[Keys.ONBOARDING_SEEN] = seen }
  }

  override val acceptedTermsVersion: Flow<String> =
    context.meetingPanelDataStore.data.map { prefs -> prefs[Keys.ACCEPTED_TERMS_VERSION].orEmpty() }

  override suspend fun setAcceptedTermsVersion(version: String) {
    context.meetingPanelDataStore.edit { prefs -> prefs[Keys.ACCEPTED_TERMS_VERSION] = version }
  }

  override suspend fun setBiometricLockEnabled(enabled: Boolean) {
    context.meetingPanelDataStore.edit { prefs -> prefs[Keys.BIOMETRIC_LOCK] = enabled }
  }

  override val historyStatusFilter: Flow<String> =
    context.meetingPanelDataStore.data.map { prefs ->
      prefs[Keys.HISTORY_STATUS_FILTER]?.takeIf { it in HISTORY_FILTER_NAMES } ?: "ALL"
    }

  override suspend fun setHistoryStatusFilter(filterName: String) {
    if (filterName !in HISTORY_FILTER_NAMES) return
    context.meetingPanelDataStore.edit { prefs -> prefs[Keys.HISTORY_STATUS_FILTER] = filterName }
  }

  override val vibrateOnTimerEnd: Flow<Boolean> =
    context.meetingPanelDataStore.data.map { prefs -> prefs[Keys.VIBRATE_ON_TIMER_END] ?: false }

  override suspend fun setVibrateOnTimerEnd(enabled: Boolean) {
    context.meetingPanelDataStore.edit { prefs -> prefs[Keys.VIBRATE_ON_TIMER_END] = enabled }
  }

  override val volumeKeysPartNav: Flow<Boolean> =
    context.meetingPanelDataStore.data.map { prefs -> prefs[Keys.VOLUME_KEYS_PART_NAV] ?: false }

  override suspend fun setVolumeKeysPartNav(enabled: Boolean) {
    context.meetingPanelDataStore.edit { prefs -> prefs[Keys.VOLUME_KEYS_PART_NAV] = enabled }
  }

  override suspend fun setLiveNotificationEnabled(enabled: Boolean) {
    context.meetingPanelDataStore.edit { prefs -> prefs[Keys.LIVE_NOTIFICATION] = enabled }
  }

  override val updateChannelId: Flow<String> =
    context.meetingPanelDataStore.data.map { prefs -> prefs[Keys.UPDATE_CHANNEL] ?: "stable" }

  override val updateWifiOnly: Flow<Boolean> =
    context.meetingPanelDataStore.data.map { prefs -> prefs[Keys.UPDATE_WIFI_ONLY] ?: true }

  override val reduceTransparency: Flow<Boolean> =
    context.meetingPanelDataStore.data.map { prefs -> prefs[Keys.REDUCE_TRANSPARENCY] ?: false }

  override val dismissedUpdateIdentity: Flow<String> =
    context.meetingPanelDataStore.data.map { prefs -> prefs[Keys.DISMISSED_UPDATE].orEmpty() }

  override val dismissedUpdateAtEpochMs: Flow<Long> =
    context.meetingPanelDataStore.data.map { prefs -> prefs[Keys.DISMISSED_UPDATE_AT] ?: 0L }

  override val lastUpdateCheckEpochMs: Flow<Long> =
    context.meetingPanelDataStore.data.map { prefs -> prefs[Keys.LAST_UPDATE_CHECK] ?: 0L }

  override suspend fun setUpdateChannelId(id: String) {
    context.meetingPanelDataStore.edit { prefs -> prefs[Keys.UPDATE_CHANNEL] = id }
  }

  override suspend fun setUpdateWifiOnly(enabled: Boolean) {
    context.meetingPanelDataStore.edit { prefs -> prefs[Keys.UPDATE_WIFI_ONLY] = enabled }
  }

  override suspend fun setReduceTransparency(enabled: Boolean) {
    context.meetingPanelDataStore.edit { prefs -> prefs[Keys.REDUCE_TRANSPARENCY] = enabled }
  }

  override suspend fun setDismissedUpdateIdentity(identity: String) {
    context.meetingPanelDataStore.edit { prefs -> prefs[Keys.DISMISSED_UPDATE] = identity }
  }

  override suspend fun setDismissedUpdateAtEpochMs(epochMs: Long) {
    context.meetingPanelDataStore.edit { prefs -> prefs[Keys.DISMISSED_UPDATE_AT] = epochMs }
  }

  override suspend fun setLastUpdateCheckEpochMs(epochMs: Long) {
    context.meetingPanelDataStore.edit { prefs -> prefs[Keys.LAST_UPDATE_CHECK] = epochMs }
  }

  override val themeChoice: Flow<String> =
    context.meetingPanelDataStore.data.map { prefs ->
      // "" = nunca escolhido no nativo (adota o do /remote na 1ª sincronização).
      prefs[Keys.THEME_CHOICE]?.takeIf { it in setOf("system", "light", "dark") } ?: ""
    }

  override suspend fun setThemeChoice(choice: String) {
    if (choice !in setOf("system", "light", "dark")) return
    mirrorThemeChoice(choice)
    context.meetingPanelDataStore.edit { prefs -> prefs[Keys.THEME_CHOICE] = choice }
  }

  /**
   * Espelho síncrono do tema p/ o 1º frame (barras do sistema no
   * onCreate, antes do DataStore emitir): SharedPreferences lê na
   * hora, sem bloquear a main thread esperando o Flow. O DataStore
   * segue sendo a fonte; isto é só cache de leitura inicial.
   */
  fun mirrorThemeChoice(choice: String) {
    if (choice !in setOf("system", "light", "dark")) return
    context.getSharedPreferences(UI_MIRROR_PREFS, Context.MODE_PRIVATE)
      .edit().putString("theme_choice", choice).apply()
  }

  /** Tema persistido lido já no onCreate; "" = nunca escolhido. */
  fun themeChoiceSync(): String =
    context.getSharedPreferences(UI_MIRROR_PREFS, Context.MODE_PRIVATE)
      .getString("theme_choice", "")
      ?.takeIf { it in setOf("system", "light", "dark") } ?: ""

  override val languageChoice: Flow<String> =
    context.meetingPanelDataStore.data.map { prefs ->
      val choice =
        prefs[Keys.LANGUAGE_CHOICE]?.takeIf { it in setOf("system", "pt", "en") } ?: "system"
      // Semeia o espelho síncrono: quem já tinha idioma salvo antes
      // desta versão ganha o mirror na 1ª leitura do DataStore.
      mirrorLanguageChoice(choice)
      choice
    }

  override suspend fun setLanguageChoice(choice: String) {
    if (choice !in setOf("system", "pt", "en")) return
    context.meetingPanelDataStore.edit { prefs -> prefs[Keys.LANGUAGE_CHOICE] = choice }
    mirrorLanguageChoice(choice)
  }

  /**
   * Espelho síncrono do idioma p/ attachBaseContext() (notificação,
   * tile), sem bloquear a main thread com runBlocking no DataStore
   * a cada abertura. DataStore segue a fonte; isto é cache inicial.
   */
  fun mirrorLanguageChoice(choice: String) {
    if (choice !in setOf("system", "pt", "en")) return
    if (languageChoiceSync() == choice) return
    context.getSharedPreferences(UI_MIRROR_PREFS, Context.MODE_PRIVATE)
      .edit().putString("language_choice", choice).apply()
  }

  /** Idioma do espelho; null = ainda não semeado (1ª vez pós-update). */
  fun languageChoiceSync(): String? =
    context.getSharedPreferences(UI_MIRROR_PREFS, Context.MODE_PRIVATE)
      .getString("language_choice", null)
      ?.takeIf { it in setOf("system", "pt", "en") }

  companion object {
    private const val UI_MIRROR_PREFS = "meetingpanel_ui_mirror"
    private val HISTORY_FILTER_NAMES = setOf("ALL", "AHEAD", "ON_TRACK", "BEHIND")
    const val MAX_SAVED_PCS = 5
    const val MAX_ALIAS_LENGTH = 40
    const val MAX_MEETING_LENGTH = 80

    internal fun sanitizeLabel(raw: String, maxLen: Int): String =
      raw
        .replace(Regex("[\\r\\n\\t]+"), " ")
        .trim()
        .take(maxLen)

    private fun encodeField(value: String): String =
      URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private fun decodeField(value: String): String =
      runCatching { URLDecoder.decode(value, StandardCharsets.UTF_8.name()) }.getOrDefault(value)

    internal fun encodePcs(list: List<SavedPc>): String =
      list
        .filter { TargetResolver.isPrivateIpv4(it.host) }
        .take(MAX_SAVED_PCS)
        .joinToString(separator = "\n") { pc ->
          val aliasEnc = encodeField(sanitizeLabel(pc.alias, MAX_ALIAS_LENGTH))
          val meetingEnc = encodeField(sanitizeLabel(pc.lastMeetingLabel, MAX_MEETING_LENGTH))
          "${pc.host}|${pc.lastUsedEpochMs}|$aliasEnc|$meetingEnc"
        }

    internal fun decodePcs(raw: String): List<SavedPc> {
      if (raw.isBlank()) return emptyList()
      return raw
        .lineSequence()
        .mapNotNull { line ->
          val parts = line.split('|')
          if (parts.size < 2) return@mapNotNull null
          val host = parts[0].trim()
          if (!TargetResolver.isPrivateIpv4(host)) return@mapNotNull null
          val ts = parts[1].trim().toLongOrNull() ?: 0L
          val alias =
            if (parts.size >= 3) sanitizeLabel(decodeField(parts[2]), MAX_ALIAS_LENGTH) else ""
          val meetingLabel =
            if (parts.size >= 4) sanitizeLabel(decodeField(parts[3]), MAX_MEETING_LENGTH) else ""
          SavedPc(
            host = host,
            lastUsedEpochMs = ts,
            alias = alias,
            lastMeetingLabel = meetingLabel,
          )
        }
        .distinctBy { it.host }
        .take(MAX_SAVED_PCS)
        .toList()
    }
  }
}
