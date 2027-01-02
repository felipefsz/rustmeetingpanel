package com.example.ui.remote

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.example.core.RemotePart
import com.example.core.RemoteState
import com.example.core.nextCueTarget
import org.json.JSONObject

enum class VolumeCueDirection {
  NEXT,
  PREVIOUS,
}

/** Contrato leve entre MainActivity e a tela remota p/ teclas físicas. */
interface HardwareVolumeKeyHost {
  fun setVolumeKeyHandler(handler: ((VolumeCueDirection) -> Boolean)?)
}

internal data class VolumeCueAction(
  val payload: JSONObject,
  val targetId: String,
  val targetTitle: String,
  val direction: VolumeCueDirection,
  val isAirMode: Boolean,
)

/** Parte anterior à selecionada; null na primeira/sem seleção. */
internal fun previousCueTarget(s: RemoteState): RemotePart? {
  val program = s.meeting?.program.orEmpty()
  if (program.isEmpty()) return null
  val idx = program.indexOfFirst { it.id == s.overlay.selectedPartId }
  if (idx <= 0) return null
  return program[idx - 1]
}

/**
 * Resolve a ação de volume espelhando `nextCueBehavior`:
 * "preview" só prepara (select/nextCue em prévia); "air" põe no ar
 * e quem chama EXIGE confirmação antes de postar (bloco 40).
 */
internal fun resolveVolumeCueAction(
  state: RemoteState,
  direction: VolumeCueDirection,
): VolumeCueAction? {
  val isAir = state.settings.nextCueBehavior == "air"
  return when (direction) {
    VolumeCueDirection.NEXT -> {
      val target = nextCueTarget(state) ?: return null
      VolumeCueAction(
        payload = JSONObject().put("action", "nextCue"),
        targetId = target.id,
        targetTitle = target.title,
        direction = direction,
        isAirMode = isAir,
      )
    }
    VolumeCueDirection.PREVIOUS -> {
      val target = previousCueTarget(state) ?: return null
      val payload =
        if (isAir) JSONObject().put("action", "part").put("partId", target.id)
        else JSONObject().put("action", "select").put("partId", target.id)
      VolumeCueAction(
        payload = payload,
        targetId = target.id,
        targetTitle = target.title,
        direction = direction,
        isAirMode = isAir,
      )
    }
  }
}

/**
 * Confirmação do modo ar só vale p/ o alvo congelado: se SSE/troca
 * mudou a próxima/anterior enquanto o diálogo estava aberto, o
 * Confirmar desabilita em vez de pôr outra parte no ar.
 */
internal fun volumeCueConfirmEnabled(
  frozen: VolumeCueAction,
  currentState: RemoteState?,
): Boolean {
  if (currentState == null || currentState.settings.nextCueBehavior != "air") return false
  val current = resolveVolumeCueAction(currentState, frozen.direction) ?: return false
  return current.targetId == frozen.targetId
}

/**
 * Modal aberto p/ fins de volume: QUALQUER folha (SheetVisibility
 * conta todas as que usam sheetCap — semana, cântico, lower, QR,
 * editores, checklist, tutorial, update, histórico, relatório,
 * busca, configurações), modo só-temporizador, confirmações e
 * estados explícitos da tela. Diálogos/menus são janelas próprias
 * do Android e a tecla nem chega à Activity; mesmo assim as
 * confirmações conhecidas entram aqui por defesa em profundidade.
 */
internal fun volumeModalOpen(
  sheetOpenCount: Int,
  week: Boolean,
  song: Boolean,
  settings: Boolean,
  lower: Boolean,
  qrManager: Boolean,
  search: Boolean,
  speakerTimer: Boolean,
  history: Boolean,
  report: Boolean,
  pendingLiveSearch: Boolean,
  pendingVolumeConfirm: Boolean,
  confirmHideLiveMedia: Boolean,
  overlayPreview: Boolean = false,
): Boolean =
  sheetOpenCount > 0 ||
    week ||
    song ||
    settings ||
    lower ||
    qrManager ||
    search ||
    speakerTimer ||
    history ||
    report ||
    pendingLiveSearch ||
    pendingVolumeConfirm ||
    confirmHideLiveMedia ||
    overlayPreview

/**
 * Liga volume+/− à navegação de partes: opt-in, só operar, nunca
 * em prévia nem com modal aberto. Sem alvo (primeira/última parte,
 * sem programa) retorna false e a tecla volta a ajustar o volume
 * do aparelho — nada de tecla morta. Modo ar não posta aqui:
 * pede confirmação congelada a quem chama.
 */
@Composable
internal fun VolumeKeysPartNavEffect(
  enabled: Boolean,
  canOperate: Boolean,
  modalOpen: Boolean,
  isPreview: Boolean,
  currentState: RemoteState?,
  onPreviewCue: (VolumeCueAction) -> Unit,
  onAirCue: (VolumeCueAction) -> Unit,
) {
  val context = LocalContext.current
  val latestState by rememberUpdatedState(currentState)
  val latestPreview by rememberUpdatedState(onPreviewCue)
  val latestAir by rememberUpdatedState(onAirCue)
  DisposableEffect(context, enabled, canOperate, modalOpen, isPreview) {
    val hostActivity = context.findVolumeHostActivity() as? HardwareVolumeKeyHost
    if (enabled && canOperate && !modalOpen && !isPreview && hostActivity != null) {
      hostActivity.setVolumeKeyHandler { direction ->
        val st = latestState ?: return@setVolumeKeyHandler false
        val action = resolveVolumeCueAction(st, direction) ?: return@setVolumeKeyHandler false
        if (action.isAirMode) latestAir(action) else latestPreview(action)
        true
      }
    } else {
      hostActivity?.setVolumeKeyHandler(null)
    }
    onDispose { hostActivity?.setVolumeKeyHandler(null) }
  }
}

private tailrec fun Context.findVolumeHostActivity(): Activity? =
  when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findVolumeHostActivity()
    else -> null
  }
