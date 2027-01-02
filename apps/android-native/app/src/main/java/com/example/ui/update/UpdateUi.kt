package com.example.ui.update

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.UpdateChannel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.LocalizedSheetContent
import com.example.ui.SheetHeaderRow
import com.example.ui.str
import com.example.ui.remote.findReportActivity
import com.example.ui.shell.consumeTouches
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.sheetCap
import com.example.update.UpdateUiState

private fun channelLabelRes(channel: UpdateChannel): Int =
  when (channel) {
    UpdateChannel.STABLE -> R.string.update_channel_stable
    UpdateChannel.DEV -> R.string.update_channel_dev
    UpdateChannel.ALPHA -> R.string.update_channel_alpha
  }

/**
 * Barra indeterminada (conectando/instalando). Decorativa p/ o TalkBack
 * (quem anuncia é o texto ao lado; sem isso a barra parada anunciaria
 * uma % inventada). Com as animações do sistema desligadas (escala do
 * animador = 0, reduced motion), vira segmento parcial parado — nunca
 * barra cheia, que leria "terminou" — e o texto diz o estado.
 */
@Composable
private fun IndeterminateBar(modifier: Modifier = Modifier) {
  val ext = LocalMeetingPanelColors.current
  val context = LocalContext.current
  val animationsOff =
    remember(context) {
      runCatching {
        Settings.Global.getFloat(
          context.contentResolver,
          Settings.Global.ANIMATOR_DURATION_SCALE,
          1f,
        ) == 0f
      }.getOrDefault(false)
    }
  val barModifier =
    modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(999.dp)).clearAndSetSemantics {}
  if (animationsOff) {
    LinearProgressIndicator(
      progress = { 0.38f },
      modifier = barModifier,
      color = ext.tealAccent,
      trackColor = ext.hairline,
    )
  } else {
    LinearProgressIndicator(
      modifier = barModifier,
      color = ext.tealAccent,
      trackColor = ext.hairline,
    )
  }
}

/**
 * Estado pós-download: barra animada + "Instalando…" até o resultado real
 * da sessão do PackageInstaller (ou o app reiniciar na nova versão).
 * aria-live via liveRegion polite, mesmo padrão dos outros estados.
 */
@Composable
private fun InstallingStatus(
  modifier: Modifier = Modifier,
  // Sheet sobre a seção: tags distintas p/ não duplicar na árvore.
  testTag: String = "update_installing",
) {
  val ext = LocalMeetingPanelColors.current
  Column(
    modifier = modifier.fillMaxWidth().testTag(testTag),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    IndeterminateBar()
    Text(
      text = stringResource(R.string.update_installing_detail),
      style = MaterialTheme.typography.bodyMedium,
      color = ext.muted,
      modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
  }
}

/**
 * Activity real p/ startActivity: com idioma forçado o LocalContext
 * é createConfigurationContext() (não-Activity) e startActivity sem
 * FLAG_ACTIVITY_NEW_TASK falha calado no runCatching — mesma
 * correção do relatório (findReportActivity).
 */
@Composable
private fun rememberHostActivity(): Activity? {
  val context = LocalContext.current
  return (androidx.activity.compose.LocalActivityResultRegistryOwner.current
    as? Activity) ?: context.findReportActivity()
}

/** Abre "instalar apps desconhecidos" deste app nas configurações do Android. */
@Composable
private fun InstallPermissionButton(modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val activity = rememberHostActivity()
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(
      text = stringResource(R.string.update_install_permission_hint),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.error,
    )
    OutlinedButton(
      onClick = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          runCatching {
            val intent = Intent(
              Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
              Uri.parse("package:${context.packageName}"),
            )
            if (activity == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            (activity ?: context).startActivity(intent)
          }
        }
      },
      modifier = modifier.fillMaxWidth().heightIn(min = 48.dp)
        .minimumInteractiveComponentSize().testTag("update_install_permission"),
      shape = MaterialTheme.shapes.small,
    ) {
      Text(stringResource(R.string.update_install_permission))
    }
  }
}

/**
 * Aviso discreto de atualização (padrão toast/notificação do painel:
 * superfície, linha fina, régua de acento à esquerda). Quem chama decide
 * mostrar — nunca durante a reunião (ver canShowUpdateBanner).
 */
@Composable
fun UpdateBanner(
  state: UpdateUiState,
  onOpen: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val offer = state.offer ?: return
  val ext = LocalMeetingPanelColors.current
  // Baixando/instalando, o banner vira o estado (fechar o sheet não pode
  // devolver um "nova versão disponível" mudo) e perde o "Depois".
  val busy = state.downloading || state.installing || state.installAwaitingResult
  Surface(
    onClick = onOpen,
    modifier =
      modifier.fillMaxWidth().consumeTouches()
        .semantics { liveRegion = LiveRegionMode.Polite }
        .testTag("update_banner"),
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, ext.hairline),
    shadowElevation = 6.dp,
  ) {
    Row(modifier = Modifier.height(IntrinsicSize.Min).heightIn(min = 56.dp)) {
      Box(modifier = Modifier.width(4.dp).fillMaxHeight().background(ext.ministry))
      Column(
        modifier = Modifier.weight(1f).padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          text =
            when {
              state.installing || state.installAwaitingResult ->
                stringResource(R.string.update_installing)
              state.downloading && state.downloadPercent != null ->
                stringResource(R.string.update_downloading_percent, state.downloadPercent)
              state.downloading -> stringResource(R.string.update_connecting)
              else -> stringResource(R.string.update_banner_title, offer.displayVersion)
            },
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text =
            if (state.installing || state.installAwaitingResult) {
              stringResource(R.string.update_confirm_install)
            } else {
              stringResource(
                R.string.update_banner_body,
                stringResource(channelLabelRes(state.channel)) +
                  if (offer.testSigned) " · " + stringResource(R.string.update_alpha_test_signed) else "",
              )
            },
          style = MaterialTheme.typography.bodyMedium,
          color = ext.muted,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
      TextButton(
        onClick = onOpen,
        contentPadding = PaddingValues(horizontal = 8.dp),
        modifier = Modifier.align(Alignment.CenterVertically).minimumInteractiveComponentSize(),
      ) {
        Text(stringResource(R.string.update_banner_open), maxLines = 1)
      }
      if (!busy) {
        TextButton(
          onClick = onDismiss,
          contentPadding = PaddingValues(horizontal = 8.dp),
          modifier =
            Modifier
              .align(Alignment.CenterVertically)
              .padding(end = 4.dp)
              .minimumInteractiveComponentSize()
              .testTag("update_banner_dismiss"),
        ) {
          Text(stringResource(R.string.update_banner_later), color = ext.muted, maxLines = 1)
        }
      }
    }
  }
}

/** Sheet "Novidades" + baixar/instalar. Teclado sobe junto (imePadding). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateSheet(
  state: UpdateUiState,
  meetingActive: Boolean?,
  onInstall: () -> Unit,
  onDismiss: () -> Unit,
  onRefreshInstallPermission: () -> Unit = {},
) {
  val offer = state.offer ?: return
  // Capturado no topo, fora da folha (janela nova): é ele que o
  // LocalizedSheetContent/SheetHeaderRow usam dentro dela.
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
    containerColor = MaterialTheme.colorScheme.surface,
  ) {
    LocalizedSheetContent(context) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .sheetCap()
          .imePadding()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp)
          .padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      SheetHeaderRow(
        context = context,
        eyebrow = context.str(R.string.update_sheet_eyebrow),
        title = context.str(R.string.update_sheet_title, offer.displayVersion),
        onClose = onDismiss,
        closeTestTag = "update_sheet_close_button",
        // Hierarquia de antes do cabeçalho padrão (não rebaixar).
        titleStyle = MaterialTheme.typography.headlineSmall,
      )
      Text(
        text =
          stringResource(
            R.string.update_sheet_meta,
            stringResource(channelLabelRes(state.channel)),
            "%.1f MB".format(offer.sizeBytes / 1_000_000.0),
          ),
        style = MaterialTheme.typography.bodyMedium,
        color = ext.muted,
      )
      if (offer.testSigned) {
        Text(
          text = stringResource(R.string.update_alpha_test_signed),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.error,
        )
      }
      if (offer.releaseNotes.isNotBlank()) {
        Surface(
          shape = MaterialTheme.shapes.small,
          color = ext.surfaceSoft,
          border = BorderStroke(1.dp, ext.hairline),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = offer.releaseNotes.take(4000),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(14.dp),
          )
        }
      }
      if (offer.sha256Hex.isNullOrBlank()) {
        Text(
          text = stringResource(R.string.update_no_digest),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.error,
        )
      }
      if (meetingActive != false) {
        Text(
          text = stringResource(R.string.update_during_meeting),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.error,
        )
      }
      state.errorMessageRes?.let { errorRes ->
        Text(
          text =
            if (state.errorMessageArg != null) stringResource(errorRes, state.errorMessageArg)
            else stringResource(errorRes),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.error,
          modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
      }
      if (state.needsInstallPermission) {
        InstallPermissionButton()
      }
      if (state.downloading) {
        val percent = state.downloadPercent
        if (percent != null) {
          LinearProgressIndicator(
            progress = { percent / 100f },
            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(999.dp)),
            color = ext.tealAccent,
            trackColor = ext.hairline,
          )
          // % sem liveRegion (anunciaria cada tick); o estado
          // instalando/erro é o único anúncio da folha.
          Text(
            text = stringResource(R.string.update_downloading_percent, percent),
            style = MaterialTheme.typography.bodyMedium,
            color = ext.muted,
          )
        } else {
          // Até o 1º chunk: conectando/esperando redirect, indeterminado.
          IndeterminateBar()
          Text(
            text = stringResource(R.string.update_connecting),
            style = MaterialTheme.typography.bodyMedium,
            color = ext.muted,
          )
        }
      }
      if (state.installing) {
        InstallingStatus()
      }
      Button(
        onClick = onInstall,
        enabled =
          !state.downloading && !state.installAwaitingResult && meetingActive == false &&
            !offer.sha256Hex.isNullOrBlank(),
        // Desabilitado por estar trabalhando: o rótulo é o estado
        // ("Baixando…/Instalando…"), então usa o par container da
        // paleta em vez do cinza 38% do M3, ilegível como estado.
        // Desabilitado por reunião/sem digest segue o padrão apagado.
        colors =
          if (state.downloading || state.installAwaitingResult) {
            ButtonDefaults.buttonColors(
              disabledContainerColor = MaterialTheme.colorScheme.primaryContainer,
              disabledContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
          } else {
            ButtonDefaults.buttonColors()
          },
        modifier =
          Modifier.fillMaxWidth().heightIn(min = 52.dp).minimumInteractiveComponentSize().testTag("update_install_button"),
        shape = MaterialTheme.shapes.small,
      ) {
        Text(
          text =
            stringResource(
              when {
                state.installing || state.installAwaitingResult -> R.string.update_installing
                state.downloading -> R.string.update_downloading
                else -> R.string.update_install
              }
            ),
          fontWeight = FontWeight.Bold,
        )
      }
      OutlinedButton(
        onClick = onDismiss,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).minimumInteractiveComponentSize(),
        shape = MaterialTheme.shapes.small,
      ) {
        Text(stringResource(R.string.update_banner_later))
      }
      val context = LocalContext.current
      val activity = rememberHostActivity()
      TextButton(
        onClick = {
          runCatching {
            val intent = Intent(
              Intent.ACTION_VIEW,
              Uri.parse("https://github.com/felipefsz/rustmeetingpanel/releases"),
            )
            if (activity == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            (activity ?: context).startActivity(intent)
          }
        },
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .minimumInteractiveComponentSize()
          .testTag("update_open_github_button"),
      ) {
        Text(stringResource(R.string.update_open_github))
      }
    }
    }
  }
}

/** Seção de atualização da aba Mais: canal, Wi-Fi, verificar, estado. */
@Composable
fun UpdateSection(
  state: UpdateUiState,
  onRefreshInstallPermission: () -> Unit = {},
  onSelectChannel: (UpdateChannel) -> Unit,
  onToggleWifiOnly: (Boolean) -> Unit,
  onCheckNow: () -> Unit,
  onOpenOffer: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val ext = LocalMeetingPanelColors.current
  // Voltou das configurações do Android: reconfere a permissão de instalar.
  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) onRefreshInstallPermission()
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }
  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = stringResource(R.string.update_section_title),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.semantics { heading() },
        )
        Text(
          text = stringResource(R.string.update_installed, state.installedLabel),
          style = MaterialTheme.typography.bodyMedium,
          color = ext.muted,
        )
      }
      if (state.checking) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = ext.tealAccent, strokeWidth = 2.dp)
      }
    }

    // Baixando/instalando: trocar de canal ou verificar no meio apagaria
    // a oferta e o estado da tela (setChannel limpa offer/status).
    val busy = state.downloading || state.installing || state.installAwaitingResult
    // Canal: segmentado animado 1:1 com mobile-kit.css (Estável/Teste/Alpha).
    com.example.ui.shell.PanelSegmentedControl(
      labels = UpdateChannel.entries.map { stringResource(channelLabelRes(it)) },
      selectedIndex = UpdateChannel.entries.indexOf(state.channel).coerceAtLeast(0),
      onSelect = { index -> onSelectChannel(UpdateChannel.entries[index]) },
      itemTestTags = UpdateChannel.entries.map { "update_channel_${it.id}" },
      enabled = !busy,
    )
    Text(
      text = stringResource(R.string.update_auto_note),
      style = MaterialTheme.typography.bodyMedium,
      color = ext.muted,
    )
    Text(
      text =
        stringResource(
          when (state.channel) {
            UpdateChannel.STABLE -> R.string.update_channel_stable_hint
            UpdateChannel.DEV -> R.string.update_channel_dev_hint
            UpdateChannel.ALPHA -> R.string.update_channel_alpha_hint
          }
        ),
      style = MaterialTheme.typography.bodyMedium,
      color = ext.muted,
    )

    com.example.ui.SwitchRow(
      title = stringResource(R.string.update_wifi_only),
      body = stringResource(R.string.update_wifi_only_hint),
      checked = state.wifiOnly,
      onCheckedChange = onToggleWifiOnly,
      testTag = "update_wifi_only_toggle",
    )

    state.lastInstallResultRes?.let { resultRes ->
      Text(
        text =
          if (state.lastInstallResultArg != null)
            stringResource(resultRes, state.lastInstallResultArg)
          else stringResource(resultRes),
        style = MaterialTheme.typography.bodyMedium,
        color = ext.muted,
      )
    }
    // Instalando, o InstallingStatus abaixo já diz o mesmo (com a
    // confirmação do Android): dois textos live iguais empilhados, não.
    // Ao parar pelo teto anti-travado, esta linha volta como resto.
    if (!state.installing && state.errorMessageRes == null) {
      // Único liveRegion da seção: com erro, quem anuncia é o erro.
      state.statusMessageRes?.let { statusRes ->
        Text(
          text = stringResource(statusRes),
          style = MaterialTheme.typography.bodyMedium,
          color = ext.muted,
          modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
      }
    }
    if (state.installing) {
      InstallingStatus(testTag = "update_installing_section")
    }
    state.errorMessageRes?.let { errorRes ->
      Text(
        text =
          if (state.errorMessageArg != null) stringResource(errorRes, state.errorMessageArg)
          else stringResource(errorRes),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
      )
    }
    if (state.needsInstallPermission) {
      InstallPermissionButton()
    }

    if (state.offer != null) {
      Button(
        onClick = onOpenOffer,
        modifier =
          Modifier.fillMaxWidth().heightIn(min = 52.dp).minimumInteractiveComponentSize().testTag("update_open_offer"),
        shape = MaterialTheme.shapes.small,
      ) {
        Text(
          text = stringResource(R.string.update_banner_title, state.offer.displayVersion),
          fontWeight = FontWeight.Bold,
        )
      }
    }
    OutlinedButton(
      onClick = onCheckNow,
      enabled = !state.checking && !busy,
      modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).minimumInteractiveComponentSize().testTag("update_check_now"),
      shape = MaterialTheme.shapes.small,
    ) {
      Text(
        stringResource(
          if (state.checking) R.string.update_checking else R.string.update_check_now
        )
      )
    }
    Spacer(modifier = Modifier.height(2.dp))
  }
}
