package com.example.ui.remote

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.str
import com.example.ui.theme.LocalMeetingPanelColors

/** Destino do estado buscado pelo pull-to-refresh (gate puro, testável). */
internal enum class PullRefreshGate {
  INGEST,
  /** POST otimista em voo (inclusive iniciado DEPOIS da busca): ingerir reverteria a tela. */
  DISCARD_BUSY,
  /** SSE já adiantou a revisão durante a busca. */
  DISCARD_STALE,
  /** Trocou de PC durante a busca: estado do host velho nunca entra. */
  DISCARD_HOST_CHANGED,
}

/**
 * Gate re-checado DEPOIS do fetch, imediatamente antes do ingest —
 * não basta checar antes: POST pode começar (e o SSE adiantar, e o
 * host trocar) enquanto o GET está em voo.
 */
internal fun pullRefreshGate(
  originHost: String,
  currentHost: String,
  pendingPosts: Int,
  fetchedRevision: Long,
  revisionAtStart: Long,
  currentRevision: Long,
): PullRefreshGate =
  when {
    originHost != currentHost -> PullRefreshGate.DISCARD_HOST_CHANGED
    pendingPosts > 0 -> PullRefreshGate.DISCARD_BUSY
    // Revisão buscada atrás da já aplicada (ou 0 de servidor antigo
    // depois de revisão de verdade) nunca regride a tela.
    fetchedRevision < currentRevision -> PullRefreshGate.DISCARD_STALE
    fetchedRevision in 1..revisionAtStart && currentRevision > revisionAtStart ->
      PullRefreshGate.DISCARD_STALE
    else -> PullRefreshGate.INGEST
  }

/** Só a geração dona do indicador pode desligá-lo no finally. */
internal fun pullRefreshOwnsIndicator(generation: Long, currentGeneration: Long): Boolean =
  generation == currentGeneration

/**
 * Pull-to-refresh das abas Partes/Mídias (bloco 42). O estado e a
 * busca moram no pai (RemoteNativeScreen): aqui só o gesto, o
 * indicador na paleta do painel e a ação acessível "Atualizar" p/
 * quem não usa o gesto (TalkBack). Desabilitado (prévia/print) o
 * conteúdo renderiza direto, sem gesto — a testTag fica p/ o teste
 * de render continuar achando a aba.
 *
 * O indicador nasce ABAIXO da barra glass do topo
 * ([indicatorTopPadding] = inset da barra), nunca atrás dela, e o
 * conteúdo desce o respiro do indicador durante o gesto/atualização
 * (translationY na fase de desenho, sem relayout) p/ ele não tampar
 * a busca nem o primeiro card. [statusLabel] (atualizando/
 * atualizado/falha) vai p/ nó liveRegion próprio + stateDescription
 * do contêiner focável pela acessibilidade (cd + customAction).
 * Reduzir movimento: sem escala/rotação/spinner, respiro em degrau.
 * Histórico não usa isto: dentro da folha o gesto disputaria o
 * arrastar-pra-fechar; lá atualizar continua no botão.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RemotePullToRefresh(
  isRefreshing: Boolean,
  onRefresh: () -> Unit,
  enabled: Boolean,
  testTag: String,
  indicatorTopPadding: Dp,
  modifier: Modifier = Modifier,
  statusLabel: String = "",
  content: @Composable () -> Unit,
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val refreshLabel = context.str(R.string.pull_refresh_action)
  val tagged =
    modifier
      .fillMaxSize()
      .testTag(testTag)
      .semantics {
        if (enabled) {
          contentDescription = refreshLabel
          if (statusLabel.isNotBlank()) stateDescription = statusLabel
          customActions =
            listOf(
              CustomAccessibilityAction(refreshLabel) {
                onRefresh()
                true
              }
            )
        }
      }
  if (!enabled) {
    Box(tagged) { content() }
    return
  }
  val state = rememberPullToRefreshState()
  val reduceMotion = rememberReduceMotion()
  val haptics = LocalHapticFeedback.current
  // Háptico ao cruzar o limiar (1x por puxada), sem recompor a aba:
  // snapshotFlow lê a fração fora da composição.
  LaunchedEffect(state, haptics) {
    var crossed = false
    snapshotFlow { state.distanceFraction }.collect { fraction ->
      if (fraction >= 1f && !crossed) {
        crossed = true
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
      } else if (fraction < 0.5f) {
        crossed = false
      }
    }
  }
  val respiroPx = with(LocalDensity.current) { 48.dp.toPx() }
  Box(tagged) {
    PullToRefreshBox(
      isRefreshing = isRefreshing,
      onRefresh = onRefresh,
      modifier = Modifier.fillMaxSize(),
      state = state,
      indicator = {
        val fraction = state.distanceFraction.coerceIn(0f, 1f)
        if (isRefreshing || fraction > 0f) {
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, ext.hairline),
            shadowElevation = 3.dp,
            modifier =
              Modifier
                .align(Alignment.TopCenter)
                .padding(top = indicatorTopPadding + 8.dp)
                .size(40.dp)
                .graphicsLayer {
                  alpha = if (reduceMotion || isRefreshing) 1f else fraction
                  val scale = if (reduceMotion) 1f else 0.7f + 0.3f * fraction
                  scaleX = scale
                  scaleY = scale
                },
          ) {
            Box(contentAlignment = Alignment.Center) {
              if (isRefreshing && !reduceMotion) {
                CircularProgressIndicator(
                  modifier = Modifier.size(20.dp),
                  strokeWidth = 2.dp,
                  color = ext.tealAccent,
                )
              } else {
                Icon(
                  Icons.Rounded.Refresh,
                  contentDescription = null,
                  tint = ext.tealAccent,
                  modifier =
                    Modifier.size(20.dp).graphicsLayer {
                      rotationZ = if (reduceMotion) 0f else fraction * 180f
                    },
                )
              }
            }
          }
        }
      },
    ) {
      Box(
        Modifier
          .fillMaxSize()
          .graphicsLayer {
            val fraction = state.distanceFraction.coerceIn(0f, 1f)
            val effective =
              when {
                isRefreshing -> 1f
                reduceMotion -> if (fraction >= 1f) 1f else 0f
                else -> fraction
              }
            translationY = respiroPx * effective
          }
      ) { content() }
    }
    // Nó só de anúncio (TalkBack): atualizando/atualizado/falha sem
    // roubar foco nem entrar na ordem de leitura do conteúdo.
    if (statusLabel.isNotBlank()) {
      Box(
        Modifier
          .align(Alignment.TopStart)
          .size(1.dp)
          .testTag("${testTag}_status")
          .semantics {
            liveRegion = LiveRegionMode.Polite
            contentDescription = statusLabel
          }
      )
    }
  }
}
