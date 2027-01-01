package com.example.ui.remote

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.core.RemoteSession
import com.example.core.RemoteState
import com.example.core.liveSettingsBody
import com.example.core.UpdateChannel
import com.example.core.meetingTypeBody
import com.example.ui.LanguageSelector
import com.example.ui.shell.PanelSegmentedControl
import com.example.ui.shell.glassBorder
import com.example.ui.str
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.PanelRadius
import com.example.ui.update.UpdateSection
import com.example.ui.sheetCap
import com.example.update.UpdateUiState

/**
 * Folha unificada de Configurações e Informações (preferências do celular +
 * ajustes ao vivo do painel + dados da conexão).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RemoteSettingsInfoSheet(
  host: String,
  state: RemoteState?,
  session: RemoteSession?,
  connectionLabel: String,
  isPreview: Boolean,
  canOperate: Boolean = false,
  post: Poster = { _, _, _ -> },
  themeChoice: String,
  onSelectTheme: (String) -> Unit,
  languageChoice: String,
  onSelectLanguage: (String) -> Unit,
  liveNotifEnabled: Boolean,
  onToggleLiveNotif: (Boolean) -> Unit,
  reduceTransparency: Boolean,
  onToggleReduceTransparency: (Boolean) -> Unit,
  keepScreenOn: Boolean = false,
  onToggleKeepScreenOn: (Boolean) -> Unit = {},
  vibrateOnTimerEnd: Boolean = false,
  onToggleVibrateOnTimerEnd: (Boolean) -> Unit = {},
  volumeKeysPartNav: Boolean = false,
  onToggleVolumeKeysPartNav: (Boolean) -> Unit = {},
  onScanNewQr: () -> Unit,
  onChangePc: () -> Unit,
  onDismiss: () -> Unit,
  // Atualização do app (canal próprio do celular; o do servidor é só-PC).
  updateState: UpdateUiState? = null,
  onSelectUpdateChannel: (UpdateChannel) -> Unit = {},
  onToggleUpdateWifiOnly: (Boolean) -> Unit = {},
  onCheckUpdateNow: () -> Unit = {},
  onOpenUpdateOffer: () -> Unit = {},
  onRefreshInstallPermission: () -> Unit = {},
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val st = state?.settings
  var openSettingsCategory by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>("settings_category_preferences") }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
  ) {
    // Sheet é outra janela: sem re-prover, stringResource dentro dele
    // (ex.: seção de atualização) volta ao idioma do sistema.
    CompositionLocalProvider(
      LocalContext provides context,
      LocalConfiguration provides context.resources.configuration,
    ) {
    Column(
      Modifier
        .fillMaxWidth()
        .sheetCap()
        .imePadding()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp)
        .padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(Modifier.weight(1f)) {
          Text(
            context.str(R.string.remote_settings_eyebrow),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = ext.tealAccent,
          )
          Text(
            context.str(R.string.remote_settings_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
          )
        }
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.testTag("remote_settings_close_button"),
        ) {
          Icon(Icons.Rounded.Close, contentDescription = context.str(R.string.common_cancel))
        }
      }

      CollapsibleCategory(
        title = context.str(R.string.remote_settings_controls_section),
        testTag = "settings_category_preferences",
        expandedOverride = openSettingsCategory == "settings_category_preferences",
        onExpandedChange = { open -> openSettingsCategory = if (open) "settings_category_preferences" else null },
        initiallyExpanded = true,
      ) {
      Card(
        shape = RoundedCornerShape(PanelRadius.card),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = glassBorder(),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(context.str(R.string.more_theme_title), fontWeight = FontWeight.SemiBold)
          val themeOptions =
            listOf(
              "system" to R.string.more_theme_system,
              "light" to R.string.more_theme_light,
              "dark" to R.string.more_theme_dark,
            )
          PanelSegmentedControl(
            labels = themeOptions.map { context.str(it.second) },
            selectedIndex = themeOptions.indexOfFirst { it.first == themeChoice }.coerceAtLeast(0),
            onSelect = { index -> onSelectTheme(themeOptions[index].first) },
            itemTestTags = themeOptions.map { "remote_settings_theme_${it.first}" },
          )
          HorizontalDivider(color = ext.hairline)
          Text(context.str(R.string.language_title), fontWeight = FontWeight.SemiBold)
          Text(
            context.str(R.string.language_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          LanguageSelector(
            languageChoice,
            onSelectLanguage,
            reduceTransparency = reduceTransparency,
          )
          HorizontalDivider(color = ext.hairline)
          MergedSwitchRow(
            title = context.str(R.string.more_live_timer_title),
            body = context.str(R.string.more_live_timer_body),
            checked = liveNotifEnabled,
            onCheckedChange = onToggleLiveNotif,
            testTag = "remote_settings_live_notif_switch",
          )
          HorizontalDivider(color = ext.hairline)
          MergedSwitchRow(
            title = context.str(R.string.more_reduce_transparency),
            body = context.str(R.string.more_reduce_transparency_body),
            checked = reduceTransparency,
            onCheckedChange = onToggleReduceTransparency,
            testTag = "remote_settings_reduce_transparency_switch",
          )
          HorizontalDivider(color = ext.hairline)
          MergedSwitchRow(
            title = context.str(R.string.keep_screen_on_title),
            body = context.str(R.string.keep_screen_on_body),
            checked = keepScreenOn,
            onCheckedChange = onToggleKeepScreenOn,
            testTag = "remote_settings_keep_screen_on_switch",
          )
          HorizontalDivider(color = ext.hairline)
          MergedSwitchRow(
            title = context.str(R.string.vibrate_on_timer_end_title),
            body = context.str(R.string.vibrate_on_timer_end_body),
            checked = vibrateOnTimerEnd,
            onCheckedChange = onToggleVibrateOnTimerEnd,
            testTag = "remote_settings_vibrate_timer_end_switch",
          )
          HorizontalDivider(color = ext.hairline)
          MergedSwitchRow(
            title = context.str(R.string.volume_keys_part_nav_title),
            body = context.str(R.string.volume_keys_part_nav_body),
            checked = volumeKeysPartNav,
            onCheckedChange = onToggleVolumeKeysPartNav,
            testTag = "remote_settings_volume_keys_nav_switch",
          )
        }
      }

      }
      if (updateState != null) {
        CollapsibleCategory(
          title = context.str(R.string.update_section_title),
          testTag = "settings_category_update",
          expandedOverride = openSettingsCategory == "settings_category_update",
          onExpandedChange = { open -> openSettingsCategory = if (open) "settings_category_update" else null },
          initiallyExpanded = false,
        ) {
        Card(
          shape = RoundedCornerShape(PanelRadius.card),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = glassBorder(),
          modifier = Modifier.fillMaxWidth().testTag("settings_app_update_section"),
        ) {
          UpdateSection(
            state = updateState,
            onRefreshInstallPermission = onRefreshInstallPermission,
            onSelectChannel = onSelectUpdateChannel,
            onToggleWifiOnly = onToggleUpdateWifiOnly,
            onCheckNow = onCheckUpdateNow,
            onOpenOffer = onOpenUpdateOffer,
            modifier = Modifier.padding(16.dp),
          )
        }
        }
      }

      if (st != null) {
        CollapsibleCategory(
          title = context.str(R.string.settings_panel_live_section),
          testTag = "settings_category_panel",
          expandedOverride = openSettingsCategory == "settings_category_panel",
          onExpandedChange = { open -> openSettingsCategory = if (open) "settings_category_panel" else null },
          initiallyExpanded = false,
        ) {
        Card(
          shape = RoundedCornerShape(PanelRadius.card),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = glassBorder(),
          modifier = Modifier.fillMaxWidth().testTag("settings_panel_live_section"),
        ) {
          Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!canOperate) {
              Text(
                context.str(R.string.settings_view_only_panel_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              HorizontalDivider(color = ext.hairline)
            }

            // Tipo de reunião
            Text(context.str(R.string.meeting_type_label), fontWeight = FontWeight.SemiBold)
            SettingsBody(context.str(R.string.settings_meeting_type_body))
            val meetingModes = listOf(
              "auto" to R.string.meeting_type_auto,
              "midweek" to R.string.meeting_type_midweek,
              "weekend" to R.string.meeting_type_weekend,
            )
            PanelSegmentedControl(
              labels = meetingModes.map { context.str(it.second) },
              selectedIndex = meetingModes.indexOfFirst { it.first == st.meetingMode }.coerceAtLeast(0),
              onSelect = { idx ->
                val mode = meetingModes[idx].first
                post("/api/meeting-type", meetingTypeBody(mode), context.str(meetingModes[idx].second))
              },
              itemTestTags = listOf("settings_meeting_auto", "settings_meeting_midweek", "settings_meeting_weekend"),
              enabled = canOperate,
            )

            // Capas (Meio de semana / Fim de semana)
            val coverModes = listOf(
              "publication" to R.string.settings_cover_publication,
              "banner" to R.string.settings_cover_banner,
            )
            Text(context.str(R.string.settings_cover_midweek), fontWeight = FontWeight.SemiBold)
            SettingsBody(context.str(R.string.settings_cover_body))
            PanelSegmentedControl(
              labels = coverModes.map { context.str(it.second) },
              selectedIndex = coverModes.indexOfFirst { it.first == st.coverSourceMidweek }.coerceAtLeast(0),
              onSelect = { idx ->
                post("/api/settings", liveSettingsBody { put("coverSourceMidweek", coverModes[idx].first) }, null)
              },
              itemTestTags = listOf("settings_cover_midweek_pub", "settings_cover_midweek_banner"),
              enabled = canOperate,
            )
            Text(context.str(R.string.settings_cover_weekend), fontWeight = FontWeight.SemiBold)
            PanelSegmentedControl(
              labels = coverModes.map { context.str(it.second) },
              selectedIndex = coverModes.indexOfFirst { it.first == st.coverSourceWeekend }.coerceAtLeast(0),
              onSelect = { idx ->
                post("/api/settings", liveSettingsBody { put("coverSourceWeekend", coverModes[idx].first) }, null)
              },
              itemTestTags = listOf("settings_cover_weekend_pub", "settings_cover_weekend_banner"),
              enabled = canOperate,
            )

            // Exibição padrão da capa + texto do ano
            Text(context.str(R.string.settings_cover_display_mode), fontWeight = FontWeight.SemiBold)
            SettingsBody(context.str(R.string.settings_cover_display_body))
            val coverDisplayModes = listOf(
              "cover-yeartext" to R.string.settings_cover_display_both,
              "cover" to R.string.settings_cover_display_cover,
              "yeartext" to R.string.settings_cover_display_year,
            )
            PanelSegmentedControl(
              labels = coverDisplayModes.map { context.str(it.second) },
              selectedIndex = coverDisplayModes.indexOfFirst { it.first == st.coverDisplayMode }.coerceAtLeast(0),
              onSelect = { idx ->
                post("/api/settings", liveSettingsBody { put("coverDisplayMode", coverDisplayModes[idx].first) }, null)
              },
              itemTestTags = listOf("settings_cover_display_both", "settings_cover_display_cover", "settings_cover_display_year"),
              enabled = canOperate,
            )
            MergedSwitchRow(
              title = context.str(R.string.settings_yeartext_enabled),
              body = context.str(R.string.settings_yeartext_enabled_body),
              checked = st.coverYearTextEnabled,
              enabled = canOperate,
              onCheckedChange = { v ->
                post("/api/settings", liveSettingsBody { put("coverYearTextEnabled", v) }, null)
              },
              testTag = "settings_yeartext_enabled_switch",
            )
            SettingsStepper(
              label = context.str(R.string.settings_yeartext_delay),
              value = st.coverYearTextDelaySeconds,
              range = 3..120,
              enabled = canOperate,
              testTagPrefix = "settings_yeartext_delay",
              onChange = { next ->
                post("/api/settings", liveSettingsBody { put("coverYearTextDelaySeconds", next) }, null)
              },
            )
            SettingsBody(context.str(R.string.settings_yeartext_delay_body))

            // Próxima deixa
            Text(context.str(R.string.settings_next_cue), fontWeight = FontWeight.SemiBold)
            SettingsBody(context.str(R.string.settings_next_cue_body))
            val cueModes = listOf(
              "preview" to R.string.settings_next_cue_preview,
              "air" to R.string.settings_next_cue_air,
            )
            PanelSegmentedControl(
              labels = cueModes.map { context.str(it.second) },
              selectedIndex = cueModes.indexOfFirst { it.first == st.nextCueBehavior }.coerceAtLeast(0),
              onSelect = { idx ->
                post("/api/settings", liveSettingsBody { put("nextCueBehavior", cueModes[idx].first) }, null)
              },
              itemTestTags = listOf("settings_next_cue_preview", "settings_next_cue_air"),
              enabled = canOperate,
            )

            // Atraso da auto-capa (s)
            Row(
              Modifier.fillMaxWidth().heightIn(min = 48.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                context.str(R.string.settings_auto_cover_delay),
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
              )
              FilledTonalIconButton(
                onClick = {
                  val next = (st.autoCoverDelaySeconds - 1).coerceIn(0, 120)
                  post("/api/settings", liveSettingsBody { put("autoCoverDelaySeconds", next) }, null)
                },
                enabled = canOperate && st.autoCoverDelaySeconds > 0,
                modifier = Modifier.size(48.dp).testTag("settings_auto_cover_minus"),
              ) {
                Icon(
                  Icons.Rounded.Remove,
                  contentDescription = "${context.str(R.string.settings_auto_cover_delay)}, -1s",
                )
              }
              Text(
                "${st.autoCoverDelaySeconds}s",
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                // TalkBack anuncia o valor novo ao tocar +/-.
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
              )
              FilledTonalIconButton(
                onClick = {
                  val next = (st.autoCoverDelaySeconds + 1).coerceIn(0, 120)
                  post("/api/settings", liveSettingsBody { put("autoCoverDelaySeconds", next) }, null)
                },
                enabled = canOperate && st.autoCoverDelaySeconds < 120,
                modifier = Modifier.size(48.dp).testTag("settings_auto_cover_plus"),
              ) {
                Icon(
                  Icons.Rounded.Add,
                  contentDescription = "${context.str(R.string.settings_auto_cover_delay)}, +1s",
                )
              }
            }

            SettingsBody(context.str(R.string.settings_auto_cover_delay_body))

            HorizontalDivider(color = ext.hairline)

            // QR settings
            MergedSwitchRow(
              title = context.str(R.string.settings_qr_panel),
              body = context.str(R.string.settings_qr_panel_body),
              checked = st.qrPanelEnabled,
              enabled = canOperate,
              onCheckedChange = { v ->
                post("/api/settings", liveSettingsBody { put("qrPanelEnabled", v) }, null)
              },
              testTag = "settings_qr_panel_switch",
            )
            MergedSwitchRow(
              title = context.str(R.string.settings_qr_in_part),
              body = context.str(R.string.settings_qr_in_part_body),
              checked = st.qrInPartEnabled,
              enabled = canOperate,
              onCheckedChange = { v ->
                post("/api/settings", liveSettingsBody { put("qrInPartEnabled", v) }, null)
              },
              testTag = "settings_qr_in_part_switch",
            )
            Text(context.str(R.string.settings_qr_selection_mode), fontWeight = FontWeight.SemiBold)
            SettingsBody(context.str(R.string.settings_qr_selection_body))
            val qrSelModes = listOf(
              "all" to R.string.settings_qr_mode_all,
              "selected" to R.string.settings_qr_mode_selected,
            )
            PanelSegmentedControl(
              labels = qrSelModes.map { context.str(it.second) },
              selectedIndex = qrSelModes.indexOfFirst { it.first == st.qrSelectionMode }.coerceAtLeast(0),
              onSelect = { idx ->
                post("/api/settings", liveSettingsBody { put("qrSelectionMode", qrSelModes[idx].first) }, null)
              },
              enabled = canOperate,
            )
            // Bloco 18 paridade: escolher as partes do QR no celular.
            if (st.qrSelectionMode == "selected") {
              // Otimista: clique rápido não desfaz o anterior antes do SSE.
              var qrLocal by remember(st.qrPartIds) { mutableStateOf(st.qrPartIds) }
              Text(context.str(R.string.settings_qr_parts), fontWeight = FontWeight.SemiBold)
              if (state.meeting?.program.isNullOrEmpty()) {
                SettingsBody(context.str(R.string.settings_qr_parts_empty))
              } else if (qrLocal.isEmpty()) {
                SettingsBody(context.str(R.string.settings_qr_parts_none))
              }
              state.meeting?.program.orEmpty().forEach { part ->
                val checked = part.id in qrLocal
                Row(
                  Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .toggleable(value = checked, enabled = canOperate, role = Role.Checkbox) {
                      val next =
                        if (checked) qrLocal - part.id else qrLocal + part.id
                      qrLocal = next
                      post(
                        "/api/settings",
                        liveSettingsBody {
                          put("qrPartIds", org.json.JSONArray(next))
                        },
                        null,
                      )
                    }
                    .testTag("settings_qr_part_${part.id}"),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Checkbox(checked = checked, onCheckedChange = null, enabled = canOperate)
                  Text(part.title, modifier = Modifier.weight(1f))
                }
              }
            }
            Text(context.str(R.string.settings_qr_display_mode), fontWeight = FontWeight.SemiBold)
            SettingsBody(context.str(R.string.settings_qr_display_body))
            val qrDispModes = listOf(
              "detailed" to R.string.settings_qr_display_detailed,
              "simple" to R.string.settings_qr_display_simple,
            )
            PanelSegmentedControl(
              labels = qrDispModes.map { context.str(it.second) },
              selectedIndex = qrDispModes.indexOfFirst { it.first == st.qrDisplayMode }.coerceAtLeast(0),
              onSelect = { idx ->
                post("/api/settings", liveSettingsBody { put("qrDisplayMode", qrDispModes[idx].first) }, null)
              },
              enabled = canOperate,
            )

            HorizontalDivider(color = ext.hairline)

            // Timeline automation settings
            MergedSwitchRow(
              title = context.str(R.string.settings_timeline_enabled),
              body = context.str(R.string.settings_timeline_enabled_body),
              checked = st.timelineEnabled,
              enabled = canOperate,
              onCheckedChange = { v ->
                post("/api/settings", liveSettingsBody { put("timelineEnabled", v) }, null)
              },
              testTag = "settings_timeline_enabled_switch",
            )
            MergedSwitchRow(
              title = context.str(R.string.settings_timeline_auto),
              body = context.str(R.string.settings_timeline_auto_body),
              checked = st.timelineAutomatic,
              enabled = canOperate,
              onCheckedChange = { v ->
                post("/api/settings", liveSettingsBody { put("timelineAutomatic", v) }, null)
              },
              testTag = "settings_timeline_auto_switch",
            )
            MergedSwitchRow(
              title = context.str(R.string.settings_timeline_prepare),
              body = context.str(R.string.settings_timeline_prepare_body),
              checked = st.timelineAutoPrepare,
              enabled = canOperate,
              onCheckedChange = { v ->
                post("/api/settings", liveSettingsBody { put("timelineAutoPrepare", v) }, null)
              },
              testTag = "settings_timeline_prepare_switch",
            )
            MergedSwitchRow(
              title = context.str(R.string.settings_timeline_auto_hide),
              body = context.str(R.string.settings_timeline_auto_hide_body),
              checked = st.timelineAutoStartOnHide,
              enabled = canOperate,
              onCheckedChange = { v ->
                post("/api/settings", liveSettingsBody { put("timelineAutoStartOnHide", v) }, null)
              },
              testTag = "settings_timeline_auto_hide_switch",
            )
            // Bloco 18 paridade painel: etapa temporizador, comentários
            // iniciais/finais e tolerância de ritmo.
            MergedSwitchRow(
              title = context.str(R.string.settings_timeline_timer_step),
              body = context.str(R.string.settings_timeline_timer_step_body),
              checked = st.timelineTimerStepEnabled,
              enabled = canOperate,
              onCheckedChange = { v ->
                post("/api/settings", liveSettingsBody { put("timelineTimerStepEnabled", v) }, null)
              },
              testTag = "settings_timeline_timer_step_switch",
            )
            SettingsStepper(
              label = context.str(R.string.settings_opening_timer_duration),
              value = st.timelineOpeningSeconds,
              range = 30..3600,
              step = 30,
              enabled = canOperate,
              testTagPrefix = "settings_opening_timer_duration",
              onChange = { next ->
                post("/api/settings", liveSettingsBody { put("timelineOpeningSeconds", next) }, null)
              },
            )
            SettingsStepper(
              label = context.str(R.string.settings_opening_comments),
              value = st.openingCommentsSeconds,
              range = 0..900,
              step = 15,
              enabled = canOperate,
              testTagPrefix = "settings_opening_comments",
              onChange = { next ->
                post("/api/settings", liveSettingsBody { put("openingCommentsSeconds", next) }, null)
              },
            )
            SettingsStepper(
              label = context.str(R.string.settings_closing_comments),
              value = st.closingCommentsSeconds,
              range = 0..900,
              step = 15,
              enabled = canOperate,
              testTagPrefix = "settings_closing_comments",
              onChange = { next ->
                post("/api/settings", liveSettingsBody { put("closingCommentsSeconds", next) }, null)
              },
            )
            SettingsStepper(
              label = context.str(R.string.settings_pacing_tolerance),
              value = st.timelinePacingToleranceSeconds,
              range = 5..300,
              step = 5,
              enabled = canOperate,
              testTagPrefix = "settings_pacing_tolerance",
              onChange = { next ->
                post("/api/settings", liveSettingsBody { put("timelinePacingToleranceSeconds", next) }, null)
              },
            )
            SettingsStepper(
              label = context.str(R.string.settings_pacing_warning),
              value = st.timelinePacingWarningSeconds,
              range = 5..1800,
              step = 15,
              enabled = canOperate,
              testTagPrefix = "settings_pacing_warning",
              onChange = { next ->
                post("/api/settings", liveSettingsBody { put("timelinePacingWarningSeconds", next) }, null)
              },
            )
          }
        }
      }

      }
      CollapsibleCategory(
        title = context.str(R.string.settings_pc_only_section),
        testTag = "settings_category_pc_only",
        expandedOverride = openSettingsCategory == "settings_category_pc_only",
        onExpandedChange = { open -> openSettingsCategory = if (open) "settings_category_pc_only" else null },
        initiallyExpanded = false,
      ) {
      Card(
        shape = RoundedCornerShape(PanelRadius.card),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = glassBorder(),
        modifier = Modifier.fillMaxWidth().testTag("settings_pc_only_section"),
      ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          SettingsBody(context.str(R.string.settings_pc_only_body))
          Text(
            context.str(R.string.settings_pc_only_items),
            style = MaterialTheme.typography.bodyMedium,
          )
          SettingsBody(context.str(R.string.settings_pc_only_operate_note))
        }
      }

      }
      CollapsibleCategory(
        title = context.str(R.string.remote_settings_info_section),
        testTag = "settings_category_info",
        expandedOverride = openSettingsCategory == "settings_category_info",
        onExpandedChange = { open -> openSettingsCategory = if (open) "settings_category_info" else null },
        initiallyExpanded = false,
      ) {
      Card(
        shape = RoundedCornerShape(PanelRadius.card),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = glassBorder(),
        modifier = Modifier.fillMaxWidth(),
      ) {
        val infoRows =
          listOf(
            context.str(R.string.more_pc, host),
            context.str(R.string.more_meeting, state?.meeting?.label.orEmpty()),
            "${context.str(R.string.remote_settings_connection)}: $connectionLabel" +
              if (isPreview) " (${context.str(R.string.seal_preview_mode)})" else "",
            context.str(
              R.string.more_role,
              when {
                session?.canOperate == true -> context.str(R.string.seal_operate)
                session != null -> context.str(R.string.seal_view_only)
                else -> "—"
              },
            ),
            context.str(R.string.more_profile, state?.activeProfile?.name.orEmpty()),
            "${context.str(R.string.remote_settings_version)}: ${BuildConfig.MP_VERSION_NAME}",
          )
        Column(Modifier.fillMaxWidth()) {
          infoRows.forEachIndexed { idx, line ->
            val label = line.substringBefore(":").trim()
            val value = line.substringAfter(":", "").trim().ifBlank { "—" }
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
              )
            }
            if (idx < infoRows.lastIndex) {
              HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = ext.hairline,
              )
            }
          }
        }
      }

      }
      CollapsibleCategory(
        title = context.str(R.string.remote_settings_actions_section),
        testTag = "settings_category_actions",
        expandedOverride = openSettingsCategory == "settings_category_actions",
        onExpandedChange = { open -> openSettingsCategory = if (open) "settings_category_actions" else null },
        initiallyExpanded = false,
      ) {
      OutlinedButton(
        onClick = {
          onDismiss()
          onScanNewQr()
        },
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("remote_settings_scan_qr"),
      ) {
        Icon(Icons.Rounded.QrCodeScanner, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(context.str(R.string.more_scan_other_pc))
      }
      OutlinedButton(
        onClick = {
          onDismiss()
          onChangePc()
        },
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("remote_settings_change_pc"),
      ) {
        Text(context.str(R.string.more_switch_pc))
      }
      }
    }
    }
  }
}



private fun formatStepperSeconds(total: Int): String {
  if (total < 60) return "${total}s"
  val m = total / 60; val s = total % 60
  return if (s == 0) "${m} min" else "${m} min ${s}s"
}

@Composable
fun SettingsStepper(
  label: String,
  value: Int,
  range: IntRange,
  enabled: Boolean,
  testTagPrefix: String,
  step: Int = 1,
  onChange: (Int) -> Unit,
) {
  // Otimista local: toque rápido não repete o valor velho do servidor.
  var local by remember(value) { mutableStateOf(value) }
  Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(label, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
    FilledTonalIconButton(
      onClick = { local = (local - step).coerceIn(range); onChange(local) },
      enabled = enabled && local > range.first,
      modifier = Modifier.size(48.dp).testTag("${testTagPrefix}_minus"),
    ) {
      Icon(Icons.Rounded.Remove, contentDescription = "$label, -${step}s")
    }
    Text(
      formatStepperSeconds(local),
      style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
      fontWeight = FontWeight.Bold,
      modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
    FilledTonalIconButton(
      onClick = { local = (local + step).coerceIn(range); onChange(local) },
      enabled = enabled && local < range.last,
      modifier = Modifier.size(48.dp).testTag("${testTagPrefix}_plus"),
    ) {
      Icon(Icons.Rounded.Add, contentDescription = "$label, +${step}s")
    }
  }
}

@Composable
private fun SettingsBody(text: String) {
  Text(
    text,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}
