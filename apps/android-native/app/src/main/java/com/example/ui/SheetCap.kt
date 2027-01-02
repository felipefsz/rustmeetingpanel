package com.example.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.shell.FloatingBackButton
import com.example.ui.theme.LocalMeetingPanelColors

/**
 * Quantas folhas modais estão abertas. O aviso transitório mora atrás
 * da folha (outra janela): sem isto o erro expirava em 3,5 s sem o
 * usuário nunca ver. A expiração pausa enquanto houver folha aberta.
 */
object SheetVisibility {
  var openCount by mutableIntStateOf(0)
    internal set
}

/**
 * Teto de altura da folha: no máximo 92% da tela, sem forçar altura
 * (conteúdo curto continua curto; conteúdo alto rola por dentro em
 * vez de encher a tela quicando na briga sheet × scroll aninhado).
 * Vale p/ TODA folha modal — aplicar na coluna raiz do conteúdo.
 * Também registra a folha aberta p/ o aviso não expirar atrás dela.
 */
@Composable
fun Modifier.sheetCap(): Modifier {
  val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.92f).dp
  DisposableEffect(Unit) {
    SheetVisibility.openCount++
    onDispose { SheetVisibility.openCount-- }
  }
  return this.heightIn(max = maxHeight)
}

/**
 * Idioma do app dentro de janela nova (folha modal, AlertDialog,
 * Dialog): a janela nasce com o contexto da Activity e o
 * `stringResource` volta ao idioma do sistema, ignorando o idioma
 * forçado do app. O [context] localizado é OBRIGATÓRIO e tem de ser
 * capturado FORA da folha (`val context = LocalContext.current` no
 * composable pai, nunca `remember` — trocar o idioma recompõe o pai
 * e a folha acompanha). Aplicar como primeiro filho do conteúdo da
 * folha; em AlertDialog, em cada slot (title/text/botões), pois cada
 * slot compõe dentro da janela do diálogo.
 */
@Composable
fun LocalizedSheetContent(context: Context, content: @Composable () -> Unit) {
  CompositionLocalProvider(
    LocalContext provides context,
    LocalConfiguration provides context.resources.configuration,
  ) { content() }
}

/**
 * Cabeçalho padrão de TODA folha (bloco 42): eyebrow em caixa alta
 * no locale do app (1 linha, letterSpacing do SheetHead antigo),
 * título como heading p/ TalkBack e saída de 48 dp. [context] é o
 * localizado capturado fora da folha (o mesmo do
 * [LocalizedSheetContent]); eyebrow/título já vêm resolvidos dele.
 *
 * Semântica da saída preservada por folha: [backIcon] = voltar
 * redondo flutuante à esquerda (editor que "volta", testTag
 * `floating_back`, cd Voltar); sem ele, X à direita (cd Fechar,
 * [closeTestTag] preserva a tag que a folha já tinha). [onClose]
 * nulo esconde a saída. [titleStyle] preserva hierarquia maior
 * (headlineSmall) onde ela já existia — unificar não rebaixa.
 * [leading] é o ícone decorativo opcional (Tutorial). Em fonte
 * grande as [actions] empilham abaixo do título em vez de
 * espremer título/ações na mesma linha (Relatório/Histórico).
 * Título de detalhe (parte/mídia) passa [titleMaxLines] alto p/
 * não cortar a identidade com reticências.
 */
@Composable
fun SheetHeaderRow(
  context: Context,
  eyebrow: String?,
  title: String,
  onClose: (() -> Unit)?,
  modifier: Modifier = Modifier,
  closeTestTag: String? = null,
  titleMaxLines: Int = 2,
  // Cor do eyebrow quando ela carrega significado (seção da parte);
  // padrão é o teal das outras folhas.
  eyebrowColor: Color? = null,
  backIcon: Boolean = false,
  titleStyle: TextStyle? = null,
  leading: (@Composable () -> Unit)? = null,
  actions: @Composable RowScope.() -> Unit = {},
) {
  val ext = LocalMeetingPanelColors.current
  // Fonte grande: ações (gerando/atualizar/selo) descem p/ a linha
  // de baixo; na linha do título ficam só voltar/título/X.
  val stackActions = LocalDensity.current.fontScale >= 1.3f
  Column(modifier = modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.Top,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      if (backIcon && onClose != null) {
        FloatingBackButton(onClose, context.str(R.string.nav_back_cd))
      }
      leading?.invoke()
      Column(Modifier.weight(1f)) {
        if (!eyebrow.isNullOrBlank()) {
          Text(
            eyebrow.uppercase(appLocale(context)),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = eyebrowColor ?: ext.tealAccent,
            letterSpacing = 0.8.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Text(
          title,
          style = titleStyle ?: MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          maxLines = titleMaxLines,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.semantics { heading() },
        )
      }
      if (!stackActions) actions()
      if (!backIcon && onClose != null) {
        IconButton(
          onClick = onClose,
          modifier =
            Modifier.size(48.dp)
              .then(if (closeTestTag != null) Modifier.testTag(closeTestTag) else Modifier),
        ) {
          Icon(Icons.Rounded.Close, contentDescription = context.str(R.string.sheet_close_cd))
        }
      }
    }
    if (stackActions) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
      ) { actions() }
    }
  }
}
