package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.network.TargetResolver
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.flow.Flow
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

  override suspend fun setBiometricLockEnabled(enabled: Boolean) {
    context.meetingPanelDataStore.edit { prefs -> prefs[Keys.BIOMETRIC_LOCK] = enabled }
  }

  override suspend fun setLiveNotificationEnabled(enabled: Boolean) {
    context.meetingPanelDataStore.edit { prefs -> prefs[Keys.LIVE_NOTIFICATION] = enabled }
  }

  companion object {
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
