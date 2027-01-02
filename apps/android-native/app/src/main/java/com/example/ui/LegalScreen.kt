package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.shell.statusBarTopInset
import com.example.ui.shell.contentNavBottomPadding
import com.example.core.Legal
import com.example.ui.theme.LocalMeetingPanelColors

private enum class LegalTab { TERMS, PRIVACY, LICENSES }

@Composable
private fun LegalTabsContent(modifier: Modifier = Modifier) {
  var tab by remember { mutableStateOf(LegalTab.TERMS) }
  val ext = LocalMeetingPanelColors.current
  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      val labels =
        listOf(
          LegalTab.TERMS to R.string.legal_terms_title,
          LegalTab.PRIVACY to R.string.legal_privacy_title,
          LegalTab.LICENSES to R.string.legal_licenses_title,
        )
      labels.forEach { (value, labelRes) ->
        FilterChip(
          selected = tab == value,
          onClick = { tab = value },
          label = { Text(stringResource(labelRes)) },
          modifier = Modifier.testTag("legal_tab_${value.name.lowercase()}"),
        )
      }
    }
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .weight(1f, fill = false)
          .verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      when (tab) {
        LegalTab.TERMS ->
          Text(
            stringResource(R.string.legal_terms_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
        LegalTab.PRIVACY ->
          Text(
            stringResource(R.string.legal_privacy_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
        LegalTab.LICENSES -> {
          Text(
            stringResource(R.string.legal_licenses_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Legal.licenses.forEach { (name, license) ->
            HorizontalDivider(color = ext.hairline)
            Row(
              modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                name,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
              )
              Text(
                license,
                style = MaterialTheme.typography.bodyMedium,
                color = ext.muted,
              )
            }
          }
        }
      }
    }
  }
}

/**
 * Gate de termos/privacidade (bloco 34): primeira inicialização e de novo
 * quando a versão dos termos muda após atualização. Sem aceite não avança
 * (Voltar minimiza, tratado no MainActivity); "Não concordo" só explica.
 */
@Composable
fun LegalGateScreen(firstRun: Boolean, onAccept: () -> Unit) {
  val ext = LocalMeetingPanelColors.current
  var checked by remember { mutableStateOf(false) }
  var declined by remember { mutableStateOf(false) }
  Column(
    modifier =
      Modifier
        .fillMaxSize()
        // Fundo do tema atrás das barras transparentes (antes esta
        // tela não tinha fundo: aparecia o fundo de lançamento).
        .background(
          Brush.verticalGradient(
            listOf(
              ext.treasures.copy(alpha = if (ext.isDark) 0.08f else 0.04f),
              MaterialTheme.colorScheme.background,
              MaterialTheme.colorScheme.background,
            )
          )
        )
        // Sem statusBarsPadding (bloco 36): véu glass atrás da
        // barra transparente; o respiro do topo inclui o inset.
        .padding(
          start = 20.dp,
          end = 20.dp,
          top = statusBarTopInset() + 16.dp,
          bottom = contentNavBottomPadding(minGap = 16.dp),
        )
        .testTag("legal_gate_screen"),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(
      modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().weight(1f),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        stringResource(
          if (firstRun) R.string.legal_welcome_title else R.string.legal_updated_title
        ),
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
      )
      Text(
        stringResource(
          if (firstRun) R.string.legal_welcome_body else R.string.legal_updated_body
        ),
        style = MaterialTheme.typography.bodyLarge,
        color = ext.muted,
      )
      Text(
        stringResource(R.string.legal_version, Legal.TERMS_VERSION),
        style = MaterialTheme.typography.labelMedium,
        color = ext.muted,
      )
      LegalTabsContent(modifier = Modifier.weight(1f))
    }
    Column(modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .selectable(selected = checked, role = Role.Checkbox) { checked = !checked }
            .padding(vertical = 8.dp)
            .testTag("legal_accept_check"),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Checkbox(checked = checked, onCheckedChange = { checked = it })
        Text(
          stringResource(R.string.legal_accept_check),
          style = MaterialTheme.typography.bodyMedium,
        )
      }
      if (declined) {
        Text(
          stringResource(R.string.legal_decline_help),
          style = MaterialTheme.typography.bodyMedium,
          color = ext.wine,
        )
        Spacer(Modifier.height(8.dp))
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        TextButton(
          onClick = { declined = true },
          modifier = Modifier.testTag("legal_decline_button"),
        ) {
          Text(stringResource(R.string.legal_decline))
        }
        Button(
          onClick = onAccept,
          enabled = checked,
          shape = RoundedCornerShape(999.dp),
          modifier = Modifier.height(50.dp).testTag("legal_accept_button"),
        ) {
          Text(stringResource(R.string.legal_accept), fontWeight = FontWeight.Bold)
        }
      }
    }
  }
}

/** Leitura a qualquer momento (aba Mais): termos, privacidade e licenças. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LegalSheet(onDismiss: () -> Unit) {
  // Capturado fora da folha (janela nova) p/ o idioma do app valer dentro.
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
  ) {
    LocalizedSheetContent(context) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .sheetCap()
          .padding(horizontal = 20.dp)
          .padding(bottom = 24.dp)
          .testTag("legal_sheet"),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      SheetHeaderRow(
        context = context,
        // Sem eyebrow: "Sobre" repetia o título.
        eyebrow = null,
        title = context.str(R.string.legal_about_title),
        onClose = onDismiss,
        closeTestTag = "legal_close_button",
      )
      Text(
        stringResource(R.string.legal_version, Legal.TERMS_VERSION),
        style = MaterialTheme.typography.labelMedium,
        color = ext.muted,
      )
      // Só o X do cabeçalho fecha (sem X + botão Fechar duplicados).
      LegalTabsContent(modifier = Modifier.height(420.dp))
    }
    }
  }
}
