package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.zIndex
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.core.ConnectionBanner
import com.example.core.ContrastSolver
import com.example.core.INSET_SETTLE_MS
import com.example.core.InsetPublish
import com.example.core.OverlaySnapshot
import com.example.core.insetPublishDecision
import com.example.core.QrCustomItem
import com.example.core.RemotePart
import com.example.core.RemotePartDisplay
import com.example.core.RemotePartStudy
import com.example.core.RemoteResource
import com.example.core.RemoteSession
import com.example.core.RemoteSpeaker
import com.example.core.RemoteState
import com.example.core.PendingAckTracker
import com.example.core.PostCoalescing
import com.example.core.PostQueuePolicy
import com.example.core.UpdateChannel
import com.example.core.applyOpeningSongChoice
import com.example.core.canShowUpdateBanner
import com.example.core.isMeetingActiveForUpdate
import com.example.core.nextCueTarget
import com.example.core.optimisticTimer
import com.example.core.overlaySnapshot
import com.example.core.scheduledCountdownSeconds
import com.example.core.undoSteps
import com.example.data.DeviceStorage
import com.example.network.RemoteApi
import com.example.network.RemoteApiException
import com.example.network.RemoteConnection
import com.example.network.RemoteResponse
import com.example.system.LiveTimerService
import com.example.system.SalaoWidgetProvider
import com.example.system.ShortcutTarget
import com.example.ui.remote.Ease
import com.example.ui.remote.HomeTab
import com.example.ui.remote.LiveClock
import com.example.ui.remote.LocalMeetingHistoryObserver
import com.example.ui.remote.LocalCommandPaletteSheet
import com.example.ui.remote.VolumeCueAction
import com.example.ui.remote.VolumeCueDirection
import com.example.ui.remote.VolumeKeysPartNavEffect
import com.example.ui.remote.volumeCueConfirmEnabled
import com.example.ui.remote.volumeModalOpen
import com.example.ui.remote.LocalSearchItem
import com.example.ui.remote.LocalSearchTarget
import com.example.ui.remote.LowerThirdSheet
import com.example.ui.remote.MeetingHistorySheet
import com.example.ui.remote.MeetingReportSheet
import com.example.ui.remote.SpeakerTimerOverlay
import com.example.ui.remote.TimerEndVibrationObserver
import com.example.ui.remote.vibrateTestPulse
import com.example.ui.remote.isLiveAction
import com.example.ui.remote.MediaTab
import com.example.ui.remote.MiniPlayerBar
import com.example.ui.remote.MoreTab
import com.example.ui.remote.NativeTab
import com.example.ui.remote.PartsTab
import com.example.ui.remote.PullRefreshGate
import com.example.ui.remote.pullRefreshGate
import com.example.ui.remote.pullRefreshOwnsIndicator
import com.example.ui.remote.MiniOverlayMaximizedDialog
import com.example.ui.remote.PersistentNoAirBar
import com.example.ui.remote.Poster
import com.example.ui.remote.QUICK
import com.example.ui.remote.QrManagerSheet
import com.example.ui.remote.RemoteSettingsInfoSheet
import com.example.ui.remote.STANDARD
import com.example.ui.remote.Seal
import com.example.ui.remote.ShimmerBox
import com.example.ui.remote.TimelineTab
import com.example.ui.remote.blend
import com.example.ui.remote.hexColor
import com.example.ui.remote.landscapePartsFooterSplit
import com.example.ui.remote.noAirLiftedBottomPadding
import com.example.ui.remote.mediaOnAir
import com.example.ui.remote.putAll
import com.example.ui.remote.rememberReduceMotion
import com.example.ui.remote.sceneBody
import com.example.ui.shell.FloatingRail
import com.example.ui.shell.FloatingTabBar
import com.example.ui.shell.FloatingTabItem
import com.example.ui.shell.FloatingTopBar
import com.example.ui.shell.systemNavBottomPadding
import com.example.ui.theme.HairlineDark
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.OnOverlayLight
import com.example.ui.theme.PanelRadius
import com.example.ui.theme.PaperDark
import com.example.ui.theme.PaperLight
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceLight
import com.example.ui.theme.bestOnColor
import com.example.ui.update.UpdateBanner
import com.example.update.UpdateUiState
import com.example.ui.theme.ensureContrast
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/**
 * Inset medido das barras glass sem recompor a tela a cada frame:
 * passo pequeno de animação (`animateContentSize` do No ar/miniplayer,
 * banner do topo) só publica quando a altura assenta; salto discreto
 * e 1ª medição publicam na hora. Ver `core/MeasuredInset.kt`.
 */
private class SettledInsetState {
  var publishedPx by mutableIntStateOf(0)
    private set
  private var lastMeasuredPx = 0
  private var pending: Job? = null

  fun report(measuredPx: Int, scope: CoroutineScope, jumpThresholdPx: Int) {
    val decision =
      insetPublishDecision(publishedPx, lastMeasuredPx, measuredPx, jumpThresholdPx)
    lastMeasuredPx = measuredPx
    when (decision) {
      InsetPublish.IGNORE -> {
        pending?.cancel()
        pending = null
      }
      InsetPublish.NOW -> {
        pending?.cancel()
        pending = null
        publishedPx = measuredPx
      }
      InsetPublish.SETTLE -> {
        pending?.cancel()
        pending =
          scope.launch {
            delay(INSET_SETTLE_MS)
            publishedPx = lastMeasuredPx
          }
      }
    }
  }
}

/**
 * Ação ao vivo da busca CONGELADA ao abrir a confirmação (bloco 39,
 * críticos): alvo, texto e ação não mudam com SSE/tick enquanto o
 * diálogo está aberto. Confirmar só vale p/ o alvo congelado.
 */
internal data class FrozenLiveSearch(
  val item: LocalSearchItem,
  val detail: String,
  /** Parte-alvo da próxima deixa; null = indisponível ao abrir. */
  val nextCuePartId: String?,
  /** "start"/"pause" congelado p/ o temporizador. */
  val timerAction: String,
  val coverDisplay: String,
)

/**
 * Confirmar habilitado? Próxima deixa indisponível ao abrir, ou
 * alvo que mudou com o diálogo aberto, desabilita (bloco 39).
 */
internal fun frozenLiveConfirmEnabled(
  frozen: FrozenLiveSearch,
  currentNextCuePartId: String?,
): Boolean =
  if (frozen.item.target is LocalSearchTarget.TriggerNextCue) {
    frozen.nextCuePartId != null && frozen.nextCuePartId == currentNextCuePartId
  } else {
    true
  }

/**
 * Orquestrador nativo (sem WebView) do Meeting Panel Remote.
 *
 * Mantém paridade 1:1 de API/SSE/telemetria/pareamento/revalidação/agendamento/
 * notificação ao vivo com o /remote web e adiciona:
 * - Solucionador WCAG AA automático sobre a paleta viva da capa da semana.
 * - Barra "No ar" persistente na zona do polegar com Pausar/Retomar, Ocultar
 *   (com confirmação para mídia ao vivo) e Desfazer por 15 s.
 * - Voltar hierárquico (predictive back) entre abas e saída para Conectar.
 * - Telas modularizadas em `com.example.ui.remote`.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RemoteNativeScreen(
  targetUrl: String,
  host: String,
  isPairing: Boolean,
  onChangePc: () -> Unit,
  onScanNewQr: () -> Unit,
  // Só p/ preview/print em teste: estado falso, sem rede.
  previewState: RemoteState? = null,
  themeChoice: String = "system",
  onSelectTheme: (String) -> Unit = {},
  languageChoice: String = "system",
  onSelectLanguage: (String) -> Unit = {},
  // Atualização do app: aviso fora da reunião + seção nas configurações.
  updateState: UpdateUiState? = null,
  onOpenUpdateOffer: () -> Unit = {},
  onDismissUpdateOffer: () -> Unit = {},
  onSelectUpdateChannel: (UpdateChannel) -> Unit = {},
  onToggleUpdateWifiOnly: (Boolean) -> Unit = {},
  onCheckUpdateNow: () -> Unit = {},
  onRefreshInstallPermission: () -> Unit = {},
  onMeetingActiveChange: (Boolean?) -> Unit = {},
  // Atalho do ícone do app (bloco 39): só abre tela, nunca ação.
  shortcutTarget: ShortcutTarget? = null,
  // Quando o atalho foi tocado: conectar bem depois avisa antes de
  // pular de tela (bloco 39, críticos).
  shortcutPendingSinceMs: Long = 0L,
  onConsumeShortcutTarget: () -> Unit = {},
) {
  val api = remember(host) { RemoteApi() }
  val scope = rememberCoroutineScope()
  var state by remember(host) { mutableStateOf(previewState) }
  var lastFingerprint by remember(host) { mutableStateOf<String?>(null) }
  var session by
    remember(host) {
      mutableStateOf(
        if (previewState != null) {
          RemoteSession.parse(JSONObject("{\"ok\":true,\"role\":\"operate\"}"))
        } else {
          null
        }
      )
    }
  var pairing by remember(host) { mutableStateOf(isPairing) }
  var error by remember(host) { mutableStateOf<String?>(null) }
  var notice by remember { mutableStateOf<String?>(null) }
  var lastNotice by remember { mutableStateOf("") }
  var noticeRevision by remember { mutableIntStateOf(0) }
  // Erro de ação não expira sozinho (atrás de folha ninguém via):
  // fica até toque no aviso ou aviso novo.
  var noticeSticky by remember { mutableStateOf(false) }
  var pendingPosts by remember { mutableIntStateOf(0) }
  // /api/refresh em voo (trocar/atualizar semana baixa as mídias no
  // PC e leva até 90 s): indicador global visível em qualquer aba,
  // mesmo se a folha da semana fechar — antes só o botão da folha
  // girava e o resto do app parecia parado/morto.
  var refreshInFlight by remember { mutableIntStateOf(0) }
  var undoPrev by remember { mutableStateOf<OverlaySnapshot?>(null) }
  // Dono do undo: falha/descarte de toque velho não apaga undo novo.
  var undoSeq by remember { mutableLongStateOf(0L) }
  var undoRevision by remember { mutableIntStateOf(0) }
  // Nome da ação reversível p/ a bolha No ar dizer o que desfaz.
  var undoLabel by remember { mutableStateOf("") }
  fun showNotice(msg: String?, sticky: Boolean = false) {
    if (msg != null) {
      lastNotice = msg
      notice = msg
      noticeSticky = sticky
      noticeRevision++
    } else {
      notice = null
      noticeSticky = false
    }
  }
  var calendarJson by remember(host) { mutableStateOf<JSONObject?>(null) }
  var scheduledZeroAtMs by rememberSaveable { mutableLongStateOf(0L) }
  var confirmHideLiveMedia by remember { mutableStateOf(false) }
  // Altura medida da barra de Partes (Anterior/Exibir/Próxima):
  // o No ar levantado fica acima dela mesmo com fonte grande.
  var partsActionBarHeight by remember { mutableStateOf(58.dp) }
  val undoDoneLabel = stringResource(R.string.undo_done)
  var tab by rememberSaveable { mutableStateOf(NativeTab.HOME) }
  // Sem defer de frame: o delay(16) fazia o 1o toque parecer perdido
  // (thumb mexia, conteudo ficava; 2o toque "funcionava"). Conteudo
  // troca no mesmo toque; listas sao LazyColumn (composicao barata).
  val connection by api.connection.collectAsState()
  val canOperate = session?.canOperate == true
  val effectiveConnection =
    if (previewState != null) RemoteConnection.LIVE else connection
  // Mutex POR ROTA: antes um POST lento (refresh/mídia) travava todas
  // as ações seguintes na fila (lag percebido nos botões/nav).
  val postMutexes = remember { mutableMapOf<String, Mutex>() }
  // Fila única p/ ações dependentes de cena/timer/mídia (ordem importa:
  // cena antes do start, undo em sequência); rotas lentas fora da fila.
  val orderedMutex = remember { Mutex() }
  val orderedPaths = setOf("/api/action", "/api/timer", "/api/video", "/api/speaker")
  fun mutexFor(path: String): Mutex =
    if (path in orderedPaths) orderedMutex
    else synchronized(postMutexes) { postMutexes.getOrPut(path) { Mutex() } }
  val context = LocalContext.current
  val prefs = remember(context) { DeviceStorage(context.applicationContext) }
  val liveNotifEnabled by
    remember(prefs) { prefs.liveNotificationEnabled }.collectAsState(initial = false)
  val reduceTransparency by
    remember(prefs) { prefs.reduceTransparency }.collectAsState(initial = false)
  val keepScreenOn by
    remember(prefs) { prefs.keepScreenOn }.collectAsState(initial = true)
  // Vibração ao zerar: opt-in, desligada por padrão (bloco 39).
  val vibrateOnTimerEnd by
    remember(prefs) { prefs.vibrateOnTimerEnd }.collectAsState(initial = false)
  // Botões de volume p/ partes: opt-in, desligado por padrão (bloco 40).
  val volumeKeysPartNav by
    remember(prefs) { prefs.volumeKeysPartNav }.collectAsState(initial = false)
  val reduceMotion = rememberReduceMotion()

  DisposableEffect(context, keepScreenOn) {
    val window = context.findActivity()?.window
    if (keepScreenOn) {
      window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    } else {
      window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    onDispose {
      window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
  }

  // Voltar hierárquico: abas secundárias voltam para Início antes de sair para Conectar.
  BackHandler(enabled = tab != NativeTab.HOME) {
    tab = NativeTab.HOME
  }

  val notifPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) {
        runCatching { LiveTimerService.start(context, host, state?.meeting?.label.orEmpty()) }
      } else {
        LiveTimerService.stop(context)
        scope.launch { prefs.setLiveNotificationEnabled(false) }
        showNotice(context.str(R.string.notice_notif_denied))
      }
    }

  fun setLiveNotif(enabled: Boolean) {
    if (previewState != null) return
    scope.launch { prefs.setLiveNotificationEnabled(enabled) }
    if (enabled) {
      if (
        Build.VERSION.SDK_INT >= 33 &&
          ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
          PackageManager.PERMISSION_GRANTED
      ) {
        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        return
      }
      runCatching { LiveTimerService.start(context, host, state?.meeting?.label.orEmpty()) }
    } else {
      LiveTimerService.stop(context)
    }
  }

  // Notificação em primeiro plano somente enquanto a sessão estiver ativa.
  LaunchedEffect(liveNotifEnabled, session, pairing, error) {
    if (previewState != null) return@LaunchedEffect
    if (liveNotifEnabled && session != null && !pairing && error == null) {
      runCatching { LiveTimerService.start(context, host, state?.meeting?.label.orEmpty()) }
    } else if (!liveNotifEnabled || error != null) {
      LiveTimerService.stop(context)
    }
  }
  DisposableEffect(host) {
    onDispose { if (previewState == null) LiveTimerService.stop(context) }
  }

  // Relógio vivo ÚNICO (declarado cedo: o SSE reconcilia mesmo quando
  // só o tick mudou e a tela não recompõe).
  val liveClock = remember(host) { LiveClock() }
  val lifecycleOwner = LocalLifecycleOwner.current

  // Revalidação de sessão/papel: entrada, reconexão, a cada 60 s e após 401/403.
  val sessionMutex = remember { Mutex() }
  suspend fun revalidateSession() {
    if (previewState != null || pairing) return
    sessionMutex.withLock {
      api.fetchSession(host)
        .onSuccess { fresh ->
          val expires = fresh.expiresAtEpochSec
          if (expires != null && expires * 1000 <= System.currentTimeMillis()) {
            session = null
            error = context.str(R.string.err_session_expired_qr)
            return@onSuccess
          }
          val before = session
          session = fresh
          if (error != null) error = null
          if (before != null && before.canOperate != fresh.canOperate) {
            showNotice(
              if (fresh.canOperate) context.str(R.string.notice_role_operate)
              else context.str(R.string.notice_role_view)
            )
          }
        }
        .onFailure { e ->
          if (e is RemoteApiException && e.isUnauthorized) {
            session = null
            error = context.str(R.string.err_session_revoked)
          }
        }
    }
  }

  // Coalescência/duplicata (bloco 15): geração por chave — toque novo
  // substitui o ainda enfileirado; idêntico em <400 ms é duplicata.
  val postGenerations = remember { mutableMapOf<String, Int>() }
  val pendingAcks = remember { PendingAckTracker() }
  // ingestStateJson é declarada abaixo (função local não é visível antes):
  // operatePost agenda por esta referência, preenchida logo após a declaração.
  var ingestStateJsonRef: (suspend (JSONObject, Long) -> Unit)? = null
  var lastSseRevision by remember(host) { mutableLongStateOf(0L) }
  var commandSeq by remember { mutableLongStateOf(0L) }
  var lastPostSeq by remember { mutableLongStateOf(0L) }
  // Época da fila: falha de rede descarta toques ainda enfileirados
  // (ação velha não executa atrasada quando o PC volta).
  var postQueueEpoch by remember { mutableLongStateOf(0L) }
  // Base da cadeia otimista pendente: rollback do último toque
  // falho/descartado volta p/ cá (antes da cadeia inteira), não p/
  // o estado intermediário com os otimistas anteriores dentro.
  var optimisticBaseState by remember { mutableStateOf<RemoteState?>(null) }
  var optimisticBaseSeq by remember { mutableLongStateOf(0L) }
  var lastPostSignature by remember { mutableStateOf<String?>(null) }
  var lastPostAtMs by remember { mutableLongStateOf(0L) }

  fun post(path: String, body: JSONObject, okMsg: String? = null) {
    // DOWN é só o flag do stream, não prova de PC fora: com o estado
    // chegando (polling/ressync) ele já ficou DOWN velho e recusava
    // a ação sem tentar, enquanto o slider do vídeo "funcionava" no
    // otimista local (bloco 31). Tenta o POST sempre; quem decide é
    // a resposta — sucesso ainda levanta o flag (noteReachable).
    // Gate lê a sessão FRESCA, não o snapshot `canOperate` da
    // composição que criou este closure: callback guardado (efeito
    // agendado, folha aberta) com snapshot velho barrava operador
    // com UI de operador — ou liberava view. UI e gate, mesma fonte.
    if (session?.canOperate != true) {
      showNotice(context.str(R.string.notice_view_only_device))
      return
    }
    // Um /api/refresh por vez (Home × folha da semana): o 2º toque
    // não enfileira outra baixa de mídias no PC.
    if (path == "/api/refresh" && refreshInFlight > 0) {
      showNotice(context.str(R.string.refresh_in_progress))
      return
    }
    val nowMs = SystemClock.elapsedRealtime()
    val signature = PostCoalescing.signature(path, body)
    if (
      !PostCoalescing.isRelativeAction(path, body) &&
        PostCoalescing.isDuplicate(lastPostSignature, lastPostAtMs, signature, nowMs)
    ) {
      return // clique repetido: já está a caminho, não enfileira de novo
    }
    lastPostSignature = signature
    lastPostAtMs = nowMs
    val prev = state?.let { overlaySnapshot(it) }
    val prevState = state
    val postSeq = ++lastPostSeq
    if (pendingPosts == 0 && prevState != null) {
      optimisticBaseState = prevState
      optimisticBaseSeq = 0L
    }
    // Otimista imediato: UI responde no toque, ack confirma depois.
    if (prevState != null) {
      state = applyLocalPreviewAction(prevState, path, body)
    }
    val optimisticState = state
    if (okMsg != null && path in setOf("/api/action", "/api/speaker")) {
      undoPrev = prev
      undoSeq = postSeq
      undoLabel = okMsg
      undoRevision++
    }
    val key = PostCoalescing.coalesceKey(path, body)
    val generation =
      if (key == null) 0
      else synchronized(postGenerations) {
        val next = (postGenerations[key] ?: 0) + 1
        postGenerations[key] = next
        next
      }
    val commandId = "mp-${SystemClock.elapsedRealtime()}-${++commandSeq}"
    val wireBody =
      if (path in orderedPaths) {
        JSONObject(body.toString()).put("ack", "compact").put("commandId", commandId)
      } else {
        body
      }
    pendingPosts++
    val isRefresh = path == "/api/refresh"
    if (isRefresh) refreshInFlight++
    val queueEpoch = postQueueEpoch
    fun rollbackIfLatest() {
      val base = optimisticBaseState
      if (
        base != null &&
          PostQueuePolicy.shouldRollback(
            postSeq,
            lastPostSeq,
            state?.revision,
            base.revision,
          )
      ) {
        state = base
      }
    }
    fun clearUndoIfOwn() {
      if (PostQueuePolicy.shouldClearUndo(undoSeq, postSeq)) {
        undoPrev = null
        undoSeq = 0L
      }
    }
    scope.launch {
      var awaitingSse = false
      try {
        mutexFor(path).withLock {
          // Substituído por toque mais novo enquanto esperava na fila:
          // não vai pra rede (era o lag de vários cliques).
          if (
            key != null &&
              synchronized(postGenerations) { postGenerations[key] } != generation
          ) {
            // Substituído: o toque novo manda no otimista/undo; só
            // limpa o undo se ainda era deste toque (fantasma).
            clearUndoIfOwn()
            return@withLock
          }
          if (queueEpoch != postQueueEpoch) {
            // Descartado pela falha de rede anterior: desfaz o
            // otimista (se é o último da cadeia), limpa undo próprio
            // e avisa — antes sumia calado com a tela "no ar".
            rollbackIfLatest()
            clearUndoIfOwn()
            showNotice(context.str(R.string.notice_no_connection_action), sticky = true)
            return@withLock
          }
          if (previewState != null) {
            if (okMsg != null) showNotice(okMsg)
            return@withLock
          }
          // Timeout decidido na EXECUÇÃO, com o flag fresco: toque
          // enfileirado com DOWN velho não herda o prazo curto se o
          // PC voltou enquanto esperava (e vice-versa).
          val timeouts =
            PostQueuePolicy.postTimeouts(api.connection.value == RemoteConnection.DOWN)
          api.post(host, path, wireBody, timeouts.totalMs, timeouts.connectMs)
            .onSuccess { response ->
              // Base avança: falha do próximo toque volta p/ cá,
              // não desfaz este que o PC já confirmou.
              if (optimisticState != null && postSeq > optimisticBaseSeq) {
                optimisticBaseState = optimisticState
                optimisticBaseSeq = postSeq
              }
              if (okMsg != null) showNotice(okMsg)
              val ackRevision = response.body?.optLong("revision", 0L) ?: 0L
              awaitingSse =
                synchronized(pendingAcks) {
                  pendingAcks.onAck(commandId, ackRevision, lastSseRevision)
                }
              if (awaitingSse) {
                // Limpa quando o SSE alcançar a revisão do ack (abaixo)
                // ou no timeout, se o stream cair.
                scope.launch {
                  delay(5_000)
                  if (synchronized(pendingAcks) { pendingAcks.expire(commandId) }) {
                    pendingPosts = (pendingPosts - 1).coerceAtLeast(0)
                  }
                }
              }
            }
            .onFailure {
              rollbackIfLatest()
              clearUndoIfOwn()
              if (it is RemoteApiException && it.isUnreachable) {
                // Nem conectou: descarta toques ainda na fila (ação
                // velha não executa quando o PC voltar). Só a 1ª
                // falha da época bumpa — falha velha em voo não
                // descarta toque novo feito depois do aviso.
                if (postQueueEpoch == queueEpoch) postQueueEpoch++
                showNotice(
                  context.str(R.string.notice_no_connection_action),
                  sticky = true,
                )
              } else {
                // Timeout/HTTP: pode ter executado no PC — não
                // descarta a fila nem declara "sem conexão".
                showNotice(
                  it.userMessage(context, R.string.err_connection_failed),
                  sticky = true,
                )
              }
              if (it is RemoteApiException && it.isUnauthorized) revalidateSession()
            }
        }
      } finally {
        if (isRefresh) refreshInFlight = (refreshInFlight - 1).coerceAtLeast(0)
        if (!awaitingSse) {
          pendingPosts = (pendingPosts - 1).coerceAtLeast(0)
        }
      }
    }
  }

  suspend fun operatePost(
    path: String,
    body: JSONObject,
    timeoutMs: Long,
  ): Result<RemoteResponse> {
    // Idem post(): DOWN velho não recusa sem tentar (bloco 31) e o
    // gate lê a sessão fresca, não o snapshot da composição.
    if (session?.canOperate != true) {
      return Result.failure(
        RemoteApiException(403, "viewOnly", context.str(R.string.notice_view_only_device))
      )
    }
    if (previewState != null) {
      state = state?.let { cur -> applyLocalPreviewAction(cur, path, body) }
      return Result.success(RemoteResponse(200, JSONObject()))
    }
    if (path == "/api/refresh" && refreshInFlight > 0) {
      return Result.failure(
        RemoteApiException(409, "refreshBusy", context.str(R.string.refresh_in_progress))
      )
    }
    val queueEpoch = postQueueEpoch
    val isRefresh = path == "/api/refresh"
    if (isRefresh) refreshInFlight++
    try {
    return mutexFor(path).withLock {
      if (queueEpoch != postQueueEpoch) {
        // Enfileirado antes da queda: não executa atrasado quando o
        // PC voltar; o chamador mostra o erro na folha.
        return@withLock Result.failure(
          RemoteApiException(
            0,
            "unreachable",
            context.str(R.string.notice_no_connection_action),
          )
        )
      }
      // DOWN encurta só o connect (3 s p/ provar PC fora); rota
      // lenta com PC vivo mantém o timeout pedido pelo chamador.
      val timeouts =
        PostQueuePolicy.operateTimeouts(
          api.connection.value == RemoteConnection.DOWN,
          timeoutMs,
        )
      api.post(host, path, body, timeouts.totalMs, timeouts.connectMs)
        .onSuccess { response ->
          // Paridade com o painel (renderState(payload.state)): aplica já
          // o state da resposta em vez de depender só do SSE — era assim
          // que o cântico inicial salvo não aparecia no app. Revisão/
          // fingerprint do ingest impedem regressão se o SSE adiantou.
          response.body?.optJSONObject("state")?.let { fresh ->
            scope.launch { ingestStateJsonRef?.invoke(fresh, System.currentTimeMillis()) }
          }
        }
        .onFailure {
          if (it is RemoteApiException && it.isUnreachable) {
            if (postQueueEpoch == queueEpoch) postQueueEpoch++
          }
          if (it is RemoteApiException && it.isUnauthorized) revalidateSession()
        }
    }
    } finally {
      if (isRefresh) refreshInFlight = (refreshInFlight - 1).coerceAtLeast(0)
    }
  }

  fun performUndo() {
    val prev = undoPrev ?: return
    val cur = state?.let { overlaySnapshot(it) } ?: return
    undoPrev = null
    undoSeq = 0L
    showNotice(null)
    val steps = undoSteps(prev, cur)
    steps.forEach { post(it.path, it.body, null) }
    if (steps.isNotEmpty()) showNotice(undoDoneLabel)
  }

  var showWeekSheet by remember { mutableStateOf(false) }
  var showSongSheet by remember { mutableStateOf(false) }
  var showSettingsSheet by remember { mutableStateOf(false) }
  var showLowerSheet by remember { mutableStateOf(false) }
  var showQrManagerSheet by remember { mutableStateOf(false) }
  // Bloco 39: busca rápida, só-temporizador, histórico/relatório
  // (também abertos por busca/atalho do ícone) e confirmação de
  // ação ao vivo vinda da busca.
  var showSearchSheet by rememberSaveable { mutableStateOf(false) }
  var showSpeakerTimer by rememberSaveable { mutableStateOf(false) }
  var showHistorySheet by rememberSaveable { mutableStateOf(false) }
  var showOverlayPreview by rememberSaveable { mutableStateOf(false) }
  var showReportSheet by rememberSaveable { mutableStateOf(false) }
  var recentSearchIds by remember { mutableStateOf<List<String>>(emptyList()) }
  var pendingLiveSearch by remember { mutableStateOf<FrozenLiveSearch?>(null) }
  // Confirmação congelada do volume no modo ar (bloco 40).
  var pendingVolumeCue by remember { mutableStateOf<VolumeCueAction?>(null) }
  // Destaque local do item buscado (bloco 39): nunca seleciona no PC.
  var searchFocusPartId by remember { mutableStateOf("") }
  var searchFocusMediaKey by remember { mutableStateOf("") }
  var searchFocusSongNumber by remember { mutableIntStateOf(-1) }
  var searchFocusSongOccurrence by remember { mutableIntStateOf(0) }
  var searchFocusNonce by remember { mutableIntStateOf(0) }
  var qrFocusId by remember { mutableStateOf("") }

  // Bloco 27: callbacks ESTÁVEIS p/ as abas/barras. Antes cada
  // recomposição da tela (notice, pendingPosts, undo, SSE) criava
  // lambdas novas (::post, { showWeekSheet = true }...) e a aba
  // inteira recompunha por parâmetro instável, mesmo com o state
  // igual. rememberUpdatedState aponta sempre p/ a função atual
  // (captura state/session/connection frescos, sem stale).
  val postRef = rememberUpdatedState(::post)
  val stablePost: Poster = remember { { path, body, msg -> postRef.value(path, body, msg) } }
  val operatePostRef = rememberUpdatedState(::operatePost)
  val stableOperatePost: OperatePoster =
    remember { { path, body, timeout -> operatePostRef.value(path, body, timeout) } }
  val noticeRef = rememberUpdatedState<(String) -> Unit> { msg -> showNotice(msg) }
  val stableNotice: (String) -> Unit = remember { { msg -> noticeRef.value(msg) } }
  val undoRef = rememberUpdatedState(::performUndo)
  val stableUndo: () -> Unit = remember { { undoRef.value() } }
  val openWeek: () -> Unit = remember { { showWeekSheet = true } }
  val openSong: () -> Unit = remember { { showSongSheet = true } }
  val openSettings: () -> Unit = remember { { showSettingsSheet = true } }
  val openLower: () -> Unit = remember { { showLowerSheet = true } }
  val openQrManager: () -> Unit = remember { { showQrManagerSheet = true } }
  val openSearch: () -> Unit = remember { { showSearchSheet = true } }
  val openSpeakerTimer: () -> Unit = remember { { showSpeakerTimer = true } }
  val openHistory: () -> Unit = remember { { showHistorySheet = true } }
  val openReport: () -> Unit = remember { { showReportSheet = true } }
  val goTabStable: (NativeTab) -> Unit = remember { { tab = it } }
  val selectTabIndex: (Int) -> Unit = remember { { tab = NativeTab.entries[it] } }
  val scheduleStable: (Long) -> Unit = remember { { scheduledZeroAtMs = it } }
  val actionBarHeightStable: (androidx.compose.ui.unit.Dp) -> Unit =
    remember { { height -> if (height != partsActionBarHeight) partsActionBarHeight = height } }

  // Atalho do ícone: espera o estado do PC e só abre a tela.
  // Conexão imediata navega direto; conectar bem depois do toque
  // AVISA que está abrindo pelo atalho, em vez de pular de tela
  // sem explicação (bloco 39, críticos).
  LaunchedEffect(shortcutTarget, state != null) {
    val target = shortcutTarget
    if (target != null && state != null) {
      val waitedMs = System.currentTimeMillis() - shortcutPendingSinceMs
      if (shortcutPendingSinceMs > 0L && waitedMs > 5_000L) {
        showNotice(
          context.str(
            R.string.shortcut_opening_notice,
            context.str(
              when (target) {
                ShortcutTarget.PARTS -> R.string.shortcut_target_parts
                ShortcutTarget.TIMER -> R.string.shortcut_target_timer
                ShortcutTarget.HISTORY -> R.string.shortcut_target_history
                ShortcutTarget.SEARCH -> R.string.shortcut_target_search
              }
            ),
          )
        )
      }
      when (target) {
        ShortcutTarget.PARTS -> tab = NativeTab.PARTS
        ShortcutTarget.TIMER -> showSpeakerTimer = true
        ShortcutTarget.HISTORY -> showHistorySheet = true
        ShortcutTarget.SEARCH -> showSearchSheet = true
      }
      onConsumeShortcutTarget()
    }
  }

  // Pareamento nativo: claim direto na API.
  LaunchedEffect(host, targetUrl) {
    if (previewState != null) return@LaunchedEffect
    if (isPairing) {
      pairing = true
      val token = targetUrl.substringAfter("token=", "").substringBefore("&").trim()
      if (token.isEmpty()) {
        error = context.str(R.string.err_pairing_code_missing)
        pairing = false
        return@LaunchedEffect
      }
      api.claimPair(host, token, context.str(R.string.device_name_default))
        .onSuccess {
          session = it
          pairing = false
          error = null
        }
        .onFailure {
          pairing = false
          error = it.userMessage(context, R.string.err_pairing_failed)
        }
    }
  }

  /**
   * Ingere um state do servidor (SSE ou revalidação periódica):
   * tick (fingerprint igual) só reconcilia os relógios dos campos
   * crus; mudança real parseia fora da main e troca o state.
   * Revisão menor que a já vista nunca regride (corrida SSE×fetch).
   * Deriva corrige sem pular: âncoras têm tolerância/amostra e o
   * vídeo corrige na velocidade (seek só > 1,5 s).
   */
  // Serializa SSE x ressync periódico x telemetria: sem isto os
  // parses (Dispatchers.Default) podiam pousar fora de ordem e um
  // state velho sobrescrevia o novo / fingerprint.
  val ingestMutex = remember { Mutex() }

  suspend fun ingestStateJsonLocked(json: JSONObject, receiptWallMs: Long) {
    liveClock.observeServerNow(json.optLong("serverNow", 0L), receiptWallMs)
    val revision = json.optLong("revision", 0L)
    // Revisão menor que a já aplicada nunca regride; 0 (servidor
    // antigo sem revisão) só entra antes da 1ª revisão de verdade.
    if (revision < lastSseRevision) return
    if (revision > lastSseRevision) {
      lastSseRevision = revision
      val cleared = synchronized(pendingAcks) { pendingAcks.onSseRevision(revision) }
      if (cleared > 0) pendingPosts = (pendingPosts - cleared).coerceAtLeast(0)
    }
    val fingerprint =
      withContext(Dispatchers.Default) { PostCoalescing.volatileFingerprint(json) }
    if (fingerprint == lastFingerprint && state != null) {
      val tlJson =
        json.optJSONObject("operation")?.optJSONObject("timeline") ?: JSONObject()
      val tickVideo =
        RemoteState.parseVideo(
          json.optJSONObject("overlay")?.optJSONObject("video") ?: JSONObject()
        )
      liveClock.reconcileTick(
        timer = RemoteState.parseTimer(json.optJSONObject("timer") ?: JSONObject()),
        segmentKey =
          "${tlJson.optString("sessionId")}|${tlJson.optString("activeItemId")}" +
            "|${tlJson.optString("phase")}",
        segmentElapsedSeconds = tlJson.optInt("segmentElapsedSeconds"),
        segmentRunning =
          tlJson.optString("phase") == "running" || tlJson.optString("phase") == "media",
        video = tickVideo,
        mediaRunning =
          (tickVideo.playing || tickVideo.desiredPlaying) &&
            state?.let { mediaOnAir(it) } == true,
        serverNowMs = json.optLong("serverNow", 0L),
      )
      return
    }
    val parsed = withContext(Dispatchers.Default) { RemoteState.parse(json) }
    // Mesma revisão + fingerprint diferente APLICA (antes o state
    // era descartado mas o fingerprint gravado: mudança perdida
    // p/ sempre). Fingerprint só grava depois de aplicar.
    state = parsed
    lastFingerprint = fingerprint
  }

  suspend fun ingestStateJson(json: JSONObject, receiptWallMs: Long) {
    ingestMutex.withLock { ingestStateJsonLocked(json, receiptWallMs) }
  }
  ingestStateJsonRef = ::ingestStateJson

  // Pull-to-refresh de Partes/Mídias (bloco 42): o pai é o dono
  // (single-flight, sem gate de papel — só-ver também atualiza a
  // leitura). É SÓ um GET /api/state pelo ingest de sempre: nunca
  // forceReconnect (derrubaria o SSE) nem POST /api/refresh (isso é
  // trocar semana e baixa mídia no PC). Com POST otimista em voo,
  // espera o ack (teto ~10 s) p/ não reverter a tela com estado
  // velho; o gate é RE-CHECADO depois do fetch (POST iniciado
  // durante a busca, SSE que adiantou e troca de host descartam o
  // resultado). Espera estourada avisa ação em andamento — não
  // culpa a conexão. Falha só avisa; estado fica como está.
  // Prévia: desabilitado. [pullRefreshStatus] alimenta o liveRegion
  // do gesto (atualizando/atualizado/falha).
  var pullRefreshing by remember(host) { mutableStateOf(false) }
  var pullRefreshStatus by remember(host) { mutableStateOf("") }
  // Geração dona do indicador: finally de refresh velho (host
  // trocou, outro começou) nunca zera o refresh novo.
  var pullRefreshGeneration by remember { mutableLongStateOf(0L) }
  val currentHost = rememberUpdatedState(host)
  fun onPullRefresh() {
    if (previewState != null || pullRefreshing) return
    pullRefreshing = true
    pullRefreshStatus = context.str(R.string.pull_refresh_updating)
    val generation = ++pullRefreshGeneration
    val originHost = host
    val revisionAtStart = lastSseRevision
    scope.launch {
      try {
        val deadlineMs = System.currentTimeMillis() + 10_000L
        while (
          pendingPosts > 0 &&
            currentHost.value == originHost &&
            System.currentTimeMillis() < deadlineMs
        ) {
          delay(100)
        }
        if (currentHost.value != originHost) return@launch
        if (pendingPosts > 0) {
          val msg = context.str(R.string.pull_refresh_busy)
          pullRefreshStatus = msg
          showNotice(msg)
          return@launch
        }
        val json =
          try {
            api.fetchState(originHost)
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            null
          }
        if (json == null) {
          val msg = context.str(R.string.pull_refresh_failed)
          pullRefreshStatus = msg
          showNotice(msg)
          return@launch
        }
        when (
          pullRefreshGate(
            originHost = originHost,
            currentHost = currentHost.value,
            pendingPosts = pendingPosts,
            fetchedRevision = json.optLong("revision", 0L),
            revisionAtStart = revisionAtStart,
            currentRevision = lastSseRevision,
          )
        ) {
          PullRefreshGate.INGEST -> {
            ingestStateJson(json, System.currentTimeMillis())
            pullRefreshStatus = context.str(R.string.pull_refresh_updated)
          }
          // SSE já trouxe estado mais novo: p/ quem puxou, atualizou.
          PullRefreshGate.DISCARD_STALE ->
            pullRefreshStatus = context.str(R.string.pull_refresh_updated)
          PullRefreshGate.DISCARD_BUSY -> {
            val msg = context.str(R.string.pull_refresh_busy)
            pullRefreshStatus = msg
            showNotice(msg)
          }
          PullRefreshGate.DISCARD_HOST_CHANGED -> Unit
        }
      } finally {
        if (pullRefreshOwnsIndicator(generation, pullRefreshGeneration)) {
          pullRefreshing = false
        }
      }
    }
  }

  // SSE + revalidação de sessão só com a tela em STARTED: em segundo
  // plano não gasta rede/CPU/bateria; ao voltar, reconecta e o state
  // fresco reconcilia tudo (relógios pela âncora, sem salto).
  LaunchedEffect(host, pairing, error) {
    if (previewState != null || pairing || error != null) return@LaunchedEffect
    lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
      launch {
        while (true) {
          revalidateSession()
          delay(60_000)
        }
      }
      // Revalidação periódica (30 s): confere se o app está igual ao
      // servidor mesmo com SSE vivo (evento perdido/conflate/stream
      // silencioso) e ressincroniza estado/offset. Com POST pendente
      // só observa o offset — não desfaz o otimista nem pula relógio;
      // a próxima rodada (ou o SSE do ack) converge.
      launch {
        while (true) {
          delay(30_000)
          val json = runCatching { api.fetchState(host) }.getOrNull() ?: continue
          val receiptWallMs = System.currentTimeMillis()
          if (pendingPosts > 0) {
            liveClock.observeServerNow(json.optLong("serverNow", 0L), receiptWallMs)
          } else {
            ingestStateJson(json, receiptWallMs)
          }
        }
      }
      // Conflate: coletor lento (parse) descarta estados intermediários,
      // só o mais novo importa — fila de SSE era lag acumulado.
      // Restart: exceção num evento (parse de state novo, por ex.)
      // matava o coletor p/ sempre — flag DOWN eterno, estado velho
      // e ação recusada, sem nada religar (bloco 31). Coleta de novo
      // após 1 s; snapshot do SSE reconcilia.
      var restartDelayMs = 1_000L
      while (true) {
        try {
          api.events(host).conflate().collect { json ->
        // Offset do servidor observado na RECEPÇÃO, antes de
        // fingerprint/parse (era depois do render: 1–2 s de atraso).
        val receiptWallMs = System.currentTimeMillis()
        if (json.optString("_event") == "video") {
          // Mesmo Mutex do ingest: telemetria não pousa no meio de
          // um parse de state (nem o state velho por cima dela).
          ingestMutex.withLock {
          liveClock.observeServerNow(json.optLong("serverNow", 0L), receiptWallMs)
          val sseRevision = json.optLong("revision", 0L)
          if (sseRevision in 1 until lastSseRevision) return@withLock
          if (sseRevision > lastSseRevision) {
            lastSseRevision = sseRevision
            val cleared = synchronized(pendingAcks) { pendingAcks.onSseRevision(sseRevision) }
            if (cleared > 0) {
              pendingPosts = (pendingPosts - cleared).coerceAtLeast(0)
            }
          }
          // Telemetria: copia os campos do vídeo (incl. âncora
          // telemetryAt/seekRevision) sem reparsear o state inteiro.
          val cur = state
          val tel = json.optJSONObject("video")
          if (cur != null && tel != null) {
            val v = cur.overlay.video
            if (tel.optString("sessionId").let { it.isEmpty() || it == v.sessionId }) {
              val updated =
                v.copy(
                  playing = if (tel.has("playing")) tel.optBoolean("playing") else v.playing,
                  desiredPlaying =
                    if (tel.has("desiredPlaying")) tel.optBoolean("desiredPlaying")
                    else v.desiredPlaying,
                  currentTimeSeconds =
                    if (tel.has("currentTime")) tel.optDouble("currentTime")
                    else v.currentTimeSeconds,
                  durationSeconds =
                    if (tel.has("duration")) tel.optDouble("duration") else v.durationSeconds,
                  volume = if (tel.has("volume")) tel.optInt("volume") else v.volume,
                  status = tel.optString("status", v.status),
                  showTitle =
                    if (tel.has("showTitle")) tel.optBoolean("showTitle") else v.showTitle,
                  poster = if (tel.has("poster")) tel.optString("poster") else v.poster,
                  telemetryAtMs =
                    if (tel.has("telemetryAt")) tel.optLong("telemetryAt") else v.telemetryAtMs,
                  seekRevision =
                    if (tel.has("seekRevision")) tel.optLong("seekRevision") else v.seekRevision,
                )
              // Âncora reconcilia SEMPRE (posição/telemetryAt novos);
              // o state só troca se campo VISÍVEL mudou — telemetria
              // de posição não recompõe a tela (o LiveClock interpola).
              // seekRevision conta como visível: é o sinal de que
              // o seek pousou e libera o seekHold dos sliders.
              val visibleChanged =
                updated.copy(
                  currentTimeSeconds = v.currentTimeSeconds,
                  telemetryAtMs = v.telemetryAtMs,
                ) != v
              if (visibleChanged) {
                state = cur.copy(overlay = cur.overlay.copy(video = updated))
              }
              liveClock.reconcileTelemetry(
                video = updated,
                mediaRunning =
                  (updated.playing || updated.desiredPlaying) &&
                    cur.overlay.visible &&
                    (cur.overlay.mode == "video" || cur.overlay.mode == "image") &&
                    updated.url.isNotBlank() && updated.sessionId.isNotBlank() &&
                    updated.status !in setOf("idle", "ended", "error"),
                serverNowMs = json.optLong("serverNow", 0L),
                receiptWallMs = receiptWallMs,
              )
            }
          }
          }
          // Só reseta após processar: exceção determinística no
          // parse não vira loop de 1 s (reset era antes do parse).
          restartDelayMs = 1_000L
          return@collect
        }
        ingestStateJson(json, receiptWallMs)
        restartDelayMs = 1_000L
          }
        } catch (e: kotlinx.coroutines.CancellationException) {
          throw e
        } catch (_: Exception) {
          // Backoff crescente: erro determinístico no snapshot não
          // vira loop de reconexão piscando selo/banner a cada 1 s.
          delay(restartDelayMs)
          restartDelayMs = minOf(restartDelayMs * 2, 10_000L)
        }
      }
    }
  }

  var wasDown by remember(host) { mutableStateOf(false) }
  // DOWN sustentado sem state (pós-update, PC reiniciando): o banner
  // de conexão aparece mesmo sem reunião carregada (bloco 36) — antes
  // só o texto discreto ao lado do IP. Delay evita piscar na entrada.
  var downSustained by remember(host) { mutableStateOf(false) }
  LaunchedEffect(effectiveConnection) {
    if (previewState != null) return@LaunchedEffect
    if (effectiveConnection == RemoteConnection.DOWN) {
      delay(ConnectionBanner.DOWN_BANNER_DELAY_MS)
      downSustained = true
    } else {
      downSustained = false
    }
  }
  // Ticker do aviso de expiração (crítico eng. bloco 36): sem ele o
  // banner só aparecia/atualizava quando algo recompunha a tela, e
  // o "agora" era o relógio do aparelho contra expiração do PC.
  // Atualiza a cada 30 s com o relógio do servidor estimado
  // (offset do serverNow no LiveClock).
  var expiryNowMs by remember(host) { mutableLongStateOf(System.currentTimeMillis()) }
  LaunchedEffect(session?.expiresAtEpochSec, canOperate) {
    if (previewState != null || !canOperate || session?.expiresAtEpochSec == null) {
      return@LaunchedEffect
    }
    while (true) {
      expiryNowMs = liveClock.serverNowMs()
      delay(30_000)
    }
  }
  LaunchedEffect(connection) {
    if (previewState != null) return@LaunchedEffect
    when (connection) {
      RemoteConnection.DOWN -> {
        wasDown = true
        liveClock.freezeMedia()
      }
      RemoteConnection.LIVE, RemoteConnection.POLLING -> {
        liveClock.unfreeze()
        if (wasDown) {
          wasDown = false
          revalidateSession()
        }
      }
      RemoteConnection.CONNECTING -> Unit
    }
  }

  // Aviso transitório fecha em 3.5 s (reinicia ao tocar de novo); Desfazer fica por 15 s na barra No ar.
  LaunchedEffect(noticeRevision) {
    if (noticeRevision > 0 && notice != null && !noticeSticky) {
      // Atrás de folha modal o aviso é invisível: o relógio de
      // expiração só anda com a tela livre p/ ver.
      var shownMs = 0L
      while (shownMs < 3_500L) {
        delay(250)
        if (SheetVisibility.openCount == 0) shownMs += 250
      }
      notice = null
    }
  }
  LaunchedEffect(undoRevision) {
    if (undoRevision > 0 && undoPrev != null) {
      val seqAtStart = undoSeq
      delay(15_000)
      if (undoSeq == seqAtStart) {
        undoPrev = null
        undoSeq = 0L
      }
    }
  }

  LaunchedEffect(host, session, pairing) {
    if (previewState != null || pairing || session == null) return@LaunchedEffect
    lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
      api.fetchJson(host, "/api/calendar").onSuccess { calendarJson = it }
    }
  }

  // Temporizador programado: dispara para zerar no horário da reunião.
  LaunchedEffect(scheduledZeroAtMs) {
    if (scheduledZeroAtMs <= 0L) return@LaunchedEffect
    while (true) {
      val now = System.currentTimeMillis()
      val phase = state?.timeline?.phase ?: "idle"
      if (phase != "idle" || now > scheduledZeroAtMs + 120_000) {
        scheduledZeroAtMs = 0L
        return@LaunchedEffect
      }
      val openingSec = (state?.settings?.timelineOpeningSeconds ?: 300).coerceAtLeast(1)
      if (now >= scheduledZeroAtMs - openingSec * 1000L) {
        val remaining = scheduledCountdownSeconds(now, scheduledZeroAtMs) ?: 1
        scheduledZeroAtMs = 0L
        post("/api/action", sceneBody("timer"), null)
        post("/api/timer", JSONObject().putAll("action" to "setDuration", "value" to remaining), null)
        post(
          "/api/timer",
          JSONObject().put("action", "start"),
          context.str(R.string.notice_timer_counting),
        )
        return@LaunchedEffect
      }
      delay(1_000)
    }
  }

  // Relógio vivo ÚNICO (card/No ar/timeline/mídia na mesma fase).
  // Bloco 16: loop chaveado só no liga/desliga do tick — chavear no
  // state reiniciava o delay a cada telemetria SSE; e advanceTick só
  // escreve o tick quando um segundo visível vira (folhas recompõem
  // 1×/s, não 4×/s; a tela inteira nunca).
  LaunchedEffect(state) { liveClock.reconcile(state) }
  val tickWanted = liveClock.needsTickState.value
  LaunchedEffect(tickWanted) {
    if (previewState == null && tickWanted) {
      // Tick de exibição só em STARTED (fundo não recompõe nada).
      lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
        while (true) {
          delay(200)
          liveClock.advanceTick(SystemClock.elapsedRealtime())
        }
      }
    }
  }

  // Paleta viva da capa da semana (/painel e /remote) com separação entre cor de
  // preenchimento (primary) e cor de texto/ícone (tealAccent), além de containers
  // escuros reais no modo escuro (sem cinza médio ilegível).
  val baseExt = LocalMeetingPanelColors.current
  val baseScheme = MaterialTheme.colorScheme
  val pub = state?.meeting?.theme
  val dark = baseExt.isDark
  val surfaceBg = baseScheme.surface
  val appBg = baseScheme.background

  // Bloco 27: alvos da paleta memoizados — o solver de contraste
  // (13 chamadas ensureContrast/luminância) rodava em TODA
  // recomposição da tela (notice, pending, SSE, troca de aba),
  // mesmo com a capa/tema iguais. Só recalcula quando a cor da
  // publicação, o modo escuro ou o esquema base mudam.
  val paletteTargets =
    remember(
      pub?.accent, pub?.line, pub?.title, pub?.accentSoft, pub?.lineSoft, pub?.soft,
      dark, baseScheme, baseExt,
    ) {
      val rawAccent = hexColor(pub?.accent.orEmpty(), if (dark) Color(0xFF2A6B77) else baseExt.monthAccent)
      val rawLine = hexColor(pub?.line.orEmpty(), if (dark) Color(0xFF577375) else baseExt.monthLine)
      val rawTitle = hexColor(pub?.title.orEmpty(), if (dark) Color(0xFF4F2B0F) else baseExt.monthTitle)
      val rawAccentSoft = hexColor(pub?.accentSoft.orEmpty(), baseExt.monthLineSoft)
      val rawLineSoft = hexColor(pub?.lineSoft.orEmpty(), baseExt.monthLineSoft)
      val rawSoft = hexColor(pub?.soft.orEmpty(), baseExt.monthSoft)

      val monthAccentFillTarget =
        if (dark) {
          val lum = ContrastSolver.relativeLuminance(rawAccent.toArgb())
          when {
            lum > 0.35 -> blend(rawAccent, PaperDark, 0.42f)
            lum < 0.04 -> blend(rawAccent, OnOverlayLight, 0.16f)
            else -> rawAccent
          }
        } else {
          rawAccent
        }
      val monthAccentTextTarget =
        ensureContrast(
          if (dark) blend(rawAccent, OnOverlayLight, 0.34f) else rawAccent,
          surfaceBg,
          4.5f,
        )
      val monthLineTarget =
        ensureContrast(
          if (dark) blend(rawLine, OnOverlayLight, 0.30f) else rawLine,
          surfaceBg,
          3.0f,
        )
      val monthTitleTarget =
        ensureContrast(
          if (dark) blend(rawTitle, OnOverlayLight, 0.52f) else rawTitle,
          appBg,
          4.5f,
        )
      val accentSoftTarget =
        if (dark) {
          blend(SurfaceDark, rawAccent, 0.28f)
        } else {
          if (ContrastSolver.relativeLuminance(rawAccentSoft.toArgb()) < 0.65) {
            blend(SurfaceLight, rawAccent, 0.14f)
          } else {
            rawAccentSoft
          }
        }
      val lineSoftTarget =
        if (dark) {
          blend(HairlineDark, rawLine, 0.28f)
        } else {
          if (ContrastSolver.relativeLuminance(rawLineSoft.toArgb()) < 0.55) {
            blend(SurfaceLight, rawLine, 0.22f)
          } else {
            rawLineSoft
          }
        }
      val monthSoftTarget =
        if (dark) {
          blend(PaperDark, rawTitle, 0.14f)
        } else {
          if (ContrastSolver.relativeLuminance(rawSoft.toArgb()) < 0.72) {
            blend(PaperLight, rawTitle, 0.08f)
          } else {
            rawSoft
          }
        }
        listOf(
          monthAccentFillTarget, monthAccentTextTarget, monthLineTarget,
          monthTitleTarget, accentSoftTarget, lineSoftTarget, monthSoftTarget,
        )
    }
  val monthAccentFillTarget = paletteTargets[0]
  val monthAccentTextTarget = paletteTargets[1]
  val monthLineTarget = paletteTargets[2]
  val monthTitleTarget = paletteTargets[3]
  val accentSoftTarget = paletteTargets[4]
  val lineSoftTarget = paletteTargets[5]
  val monthSoftTarget = paletteTargets[6]

  val monthAccentFill by
    animateColorAsState(monthAccentFillTarget, tween(STANDARD, easing = Ease), label = "monthAccentFill")
  val monthAccentText by
    animateColorAsState(monthAccentTextTarget, tween(STANDARD, easing = Ease), label = "monthAccentText")
  val monthLine by
    animateColorAsState(monthLineTarget, tween(STANDARD, easing = Ease), label = "monthLine")
  val monthTitle by
    animateColorAsState(monthTitleTarget, tween(STANDARD, easing = Ease), label = "monthTitle")
  val accentSoft by
    animateColorAsState(accentSoftTarget, tween(STANDARD, easing = Ease), label = "accentSoft")
  val lineSoft by
    animateColorAsState(lineSoftTarget, tween(STANDARD, easing = Ease), label = "lineSoft")
  val monthSoft by
    animateColorAsState(monthSoftTarget, tween(STANDARD, easing = Ease), label = "monthSoft")

  // ext/dynScheme com identidade estável: instância nova a cada
  // recomposição invalidava todos os leitores de
  // LocalMeetingPanelColors/MaterialTheme na subárvore (aba
  // inteira), mesmo com as cores iguais.
  val (ext, dynScheme) =
    remember(
      monthAccentFill, monthAccentText, monthLine, monthTitle,
      accentSoft, lineSoft, monthSoft, baseExt, baseScheme, dark, surfaceBg,
    ) {
      val onPrimaryDyn = bestOnColor(monthAccentFill)
      val onPrimaryContainerCand = ensureContrast(monthAccentText, accentSoft, 4.5f)
      val onPrimaryContainerDyn =
        if (ContrastSolver.contrastRatio(onPrimaryContainerCand.toArgb(), accentSoft.toArgb()) >= 4.5f) {
          onPrimaryContainerCand
        } else {
          bestOnColor(accentSoft)
        }
      val secContainerDyn = baseScheme.secondaryContainer
      val onSecContainerDyn = bestOnColor(secContainerDyn)
      val ministrySafe = if (dark) baseExt.ministry else ensureContrast(baseExt.ministry, surfaceBg, 4.5f)
      val ext =
        baseExt.copy(
          tealAccent = monthAccentText,
          treasures = if (dark) baseExt.treasures else ensureContrast(baseExt.treasures, surfaceBg, 4.5f),
          ministry = ministrySafe,
          hairline = lineSoft,
          monthTitle = monthTitle,
          monthLine = monthLine,
          monthAccent = monthAccentFill,
          monthLineSoft = lineSoft,
          monthSoft = monthSoft,
        )
      val dynScheme =
        baseScheme.copy(
          primary = monthAccentFill,
          onPrimary = onPrimaryDyn,
          primaryContainer = accentSoft,
          onPrimaryContainer = onPrimaryContainerDyn,
          secondaryContainer = secContainerDyn,
          onSecondaryContainer = onSecContainerDyn,
          outline = lineSoft,
        )
        ext to dynScheme
    }

  CompositionLocalProvider(LocalMeetingPanelColors provides ext) {
    MaterialTheme(colorScheme = dynScheme) {
      androidx.compose.material3.Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
      ) {
      val bgBrush =
        remember(ext.monthSoft, dynScheme.background) {
          Brush.verticalGradient(
            0f to ext.monthSoft,
            0.32f to dynScheme.background,
            1f to dynScheme.background,
          )
        }
      BoxWithConstraints(
        Modifier.fillMaxSize().background(bgBrush)
      ) {
        val shellMaxWidth = maxWidth
        val isTablet = maxWidth >= 600.dp && maxHeight >= 480.dp
        // Bloco 18: celular deitado usa rail à esquerda (libera o
        // rodapé p/ No ar no canto esquerdo e Exibir no direito).
        val isLandscape = maxWidth > maxHeight && maxHeight < 480.dp
        val useRail = isTablet || isLandscape
        // Bloco 25: paisagem em Partes divide a largura real entre
        // No ar (esquerda) e Anterior/Exibir/Próxima (direita) —
        // fixo 320+440 sobrepunha em celular deitado estreito.
        val shellFontScale = LocalDensity.current.fontScale
        val partsFooterSplit =
          if (isLandscape && tab == NativeTab.PARTS) {
            landscapePartsFooterSplit(shellMaxWidth, shellFontScale)
          } else {
            null
          }
        val currentState = state
        // Cópia local do ritmo p/ histórico offline; prévia nunca grava.
        LocalMeetingHistoryObserver(state = currentState, isPreview = previewState != null, host = host)
        val navBadgeMedia = currentState?.let { mediaOnAir(it) } == true
        val navBadgeTimeline = currentState?.timeline?.phase == "running"
        val navItems =
          remember(navBadgeMedia, navBadgeTimeline, context) {
            NativeTab.entries.map { item ->
              val showBadge =
                when (item) {
                  NativeTab.MEDIA -> navBadgeMedia
                  NativeTab.TIMELINE -> navBadgeTimeline
                  else -> false
                }
              FloatingTabItem(
                label = context.str(item.labelRes),
                icon = item.icon,
                showBadge = showBadge,
                testTag = "nav_tab_${item.name.lowercase()}",
              )
            }
          }

        Row(Modifier.fillMaxSize()) {
          if (useRail) {
            Box(
              Modifier.fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
              contentAlignment = Alignment.Center,
            ) {
              FloatingRail(
                items = navItems,
                selectedIndex = NativeTab.entries.indexOf(tab),
                onSelect = selectTabIndex,
                reduceTransparency = reduceTransparency,
              )
            }
          }

          // Miniplayer/No ar em TODAS as abas quando ativo (bloco 15).
          val showNoAir = currentState != null && !pairing && error == null
          val showMiniPlayer = showNoAir && currentState?.let { mediaOnAir(it) } == true
          // Barras flutuam SOBRE o conteúdo (transparência real): o
          // conteúdo rola atrás e ganha respiro no fim via bottomPadding.
          // Inset MEDIDO das barras glass (bloco 16): o chute fixo +
          // fontExtra errava nos dois sentidos em fonte grande (barra
          // cresce com título em 2 linhas/rótulos; chute a mais escondia
          // conteúdo, a menos a barra tampava o último item). Mede a
          // coluna flutuante real (já inclui navigationBarsPadding) e
          // usa como respiro do fim das listas; estimativa só no 1º frame.
          val density = LocalDensity.current
          // Inset assentado: frame de animação das barras não escreve
          // estado nem recompõe aba/lista (regressão bloco 19).
          val barsInsetState = remember { SettledInsetState() }
          val barsMeasuredPx = barsInsetState.publishedPx
          val insetJumpPx = with(density) { 28.dp.roundToPx() }
          val fontExtra =
            ((density.fontScale - 1f).coerceAtLeast(0f) * 72f).dp
          val barsEstimate =
            when {
              useRail -> if (showNoAir) 104.dp + fontExtra else 16.dp
              showMiniPlayer -> 196.dp + fontExtra
              showNoAir -> 176.dp + fontExtra
              else -> 104.dp + fontExtra
            }
          val barsInset =
            if (barsMeasuredPx > 0) with(density) { barsMeasuredPx.toDp() } + 16.dp
            else barsEstimate
          // Topo OVERLAY igual ao rodape: so circulo+pilula flutuando,
          // conteudo rola atras (antes Column em fluxo = faixa solida
          // atras do topo em todas as abas). Inset medido p/ as listas.
          val topInsetState = remember { SettledInsetState() }
          val topMeasuredPx = topInsetState.publishedPx
          // A coluna do topo inclui o inset da status bar (conteúdo
          // rola atrás dela, bloco 36): a estimativa do 1º frame soma
          // a barra p/ a lista não nascer sob a pílula do topo.
          val statusTopInset =
            with(density) { WindowInsets.statusBars.getTop(density).toDp() }
          val topInset =
            if (topMeasuredPx > 0) with(density) { topMeasuredPx.toDp() } + 4.dp
            else statusTopInset + 76.dp + fontExtra
          // Sem statusBarsPadding aqui (bloco 36): as listas rolam
          // ATRÁS da status bar transparente (véu glass no
          // MainActivity); só a coluna flutuante do topo desce o
          // inset, e o respiro das listas (topInset) já o inclui.
          Box(
            Modifier.weight(1f).fillMaxSize().imePadding()
          ) {
          Column(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().zIndex(2f)
              // onSizeChanged ANTES do padding: mede a coluna já com
              // o inset da status bar (topInset das listas).
              .onSizeChanged { topInsetState.report(it.height, scope, insetJumpPx) }
              .statusBarsPadding()
              .testTag("floating_top_column")
          ) {
            FloatingTopBar(
              title = currentState?.meeting?.label?.ifBlank { "Meeting Panel" } ?: "Meeting Panel",
              subtitle =
                listOf(
                  host,
                  when (effectiveConnection) {
                    RemoteConnection.DOWN -> context.str(R.string.seal_no_connection)
                    RemoteConnection.CONNECTING -> context.str(R.string.seal_connecting)
                    // POLLING visível na barra: state sem SSE não é
                    // "ao vivo" nem invisível (crítico design).
                    RemoteConnection.POLLING -> context.str(R.string.seal_polling)
                    RemoteConnection.LIVE -> ""
                  },
                  if (session != null && !canOperate) context.str(R.string.seal_view_only) else "",
                  if (previewState != null) context.str(R.string.seal_preview_mode) else "",
                  if (currentState?.rehearsal == true) context.str(R.string.seal_rehearsal) else "",
                ).filter { it.isNotBlank() }.joinToString(" · "),
              onBack = onChangePc,
              backContentDescription = stringResource(R.string.nav_back_cd),
              reduceTransparency = reduceTransparency,
              titleColor = ext.monthTitle,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  if (currentState != null) {
                    IconButton(
                      onClick = openSearch,
                      modifier = Modifier.testTag("remote_search_button"),
                    ) {
                      Icon(
                        Icons.Rounded.Search,
                        contentDescription = stringResource(R.string.search_open_cd),
                        tint = ext.tealAccent,
                      )
                    }
                  }
                  IconButton(
                    onClick = { showSettingsSheet = true },
                    modifier = Modifier.testTag("remote_settings_button"),
                  ) {
                    Icon(
                      Icons.Rounded.Settings,
                      contentDescription = stringResource(R.string.remote_settings_cd),
                      tint = ext.tealAccent,
                    )
                  }
                }
              },
            )

            // Banners do topo (bloco 36 + críticos design): nunca
            // empilhados (expiração suprimida com DOWN), mesma
            // animação expand+fade sincronizada nos dois (a coluna
            // do topo cresce suave e o inset medido acompanha, sem
            // salto), ações em FlowRow (fonte grande empilha em vez
            // de espremer) com cor explícita de contraste sobre o
            // fundo do banner — o primary padrão no dark sobre
            // wineSoft ficava abaixo de AA.
            val bannerEnter =
              expandVertically(tween(STANDARD, easing = Ease)) +
                fadeIn(tween(QUICK, easing = Ease))
            val bannerExit =
              shrinkVertically(tween(STANDARD, easing = Ease)) +
                fadeOut(tween(QUICK, easing = Ease))
            val downBannerAction =
              ensureContrast(ext.wine, ext.wineSoft, 4.5f)
            AnimatedVisibility(
              ConnectionBanner.showDownBanner(
                connection = effectiveConnection,
                hasState = currentState != null,
                downSustained = downSustained,
                pairing = pairing,
                hasError = error != null,
              ),
              enter = bannerEnter,
              exit = bannerExit,
            ) {
              Surface(
                shape = RoundedCornerShape(22.dp),
                color = ext.wineSoft,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shadowElevation = 6.dp,
                modifier =
                  Modifier.fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag("offline_banner"),
              ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                  Text(
                    context.str(R.string.banner_no_connection),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                  )
                  FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalArrangement = Arrangement.Center,
                  ) {
                    // Reconectar em destaque (ação principal);
                    // QR/trocar PC secundárias com contraste explícito.
                    Button(
                      onClick = {
                        api.forceReconnect()
                        scope.launch { revalidateSession() }
                      },
                      shape = RoundedCornerShape(PanelRadius.button),
                      modifier = Modifier.heightIn(min = 48.dp).testTag("offline_retry_button"),
                    ) {
                      Text(context.str(R.string.reconnect_now))
                    }
                    TextButton(
                      onClick = onScanNewQr,
                      colors =
                        ButtonDefaults.textButtonColors(contentColor = downBannerAction),
                      modifier = Modifier.heightIn(min = 48.dp).testTag("offline_repair_button"),
                    ) {
                      Text(context.str(R.string.scan_new_qr))
                    }
                    TextButton(
                      onClick = onChangePc,
                      colors =
                        ButtonDefaults.textButtonColors(contentColor = downBannerAction),
                      modifier = Modifier.heightIn(min = 48.dp).testTag("offline_change_pc"),
                    ) {
                      Text(context.str(R.string.change_pc))
                    }
                  }
                }
              }
            }

            // Operar expirando (≤15 min, sem uso p/ renovar): tom
            // de ATENÇÃO (âmbar/ouro, não o vinho do erro de
            // conexão), aviso persistente com Re-parear, igual ao
            // /remote web. Suprimido com DOWN (não empilha) e com
            // relógio do servidor + ticker de 30 s.
            val expiryWarnMinutes =
              if (previewState == null && !pairing && error == null) {
                ConnectionBanner.sessionExpiryWarnMinutes(
                  canOperate = canOperate,
                  expiresAtEpochSec = session?.expiresAtEpochSec,
                  nowEpochMs = expiryNowMs,
                  connectionDown = effectiveConnection == RemoteConnection.DOWN,
                )
              } else {
                null
              }
            val expiryBannerBg = MaterialTheme.colorScheme.secondaryContainer
            val expiryBannerAction =
              ensureContrast(ext.amber, expiryBannerBg, 4.5f)
            AnimatedVisibility(
              expiryWarnMinutes != null,
              enter = bannerEnter,
              exit = bannerExit,
            ) {
              Surface(
                shape = RoundedCornerShape(22.dp),
                color = expiryBannerBg,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shadowElevation = 6.dp,
                modifier =
                  Modifier.fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag("session_expiry_banner"),
              ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                  Text(
                    context.str(
                      R.string.banner_session_expiring,
                      (expiryWarnMinutes ?: 1L).toInt(),
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                  )
                  FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalArrangement = Arrangement.Center,
                  ) {
                    TextButton(
                      onClick = onScanNewQr,
                      colors =
                        ButtonDefaults.textButtonColors(contentColor = expiryBannerAction),
                      modifier = Modifier.heightIn(min = 48.dp).testTag("expiry_repair_button"),
                    ) {
                      Text(context.str(R.string.scan_new_qr))
                    }
                  }
                }
              }
            }

            // Semana/mídias atualizando: pílula glass com spinner +
            // barra indeterminada (o servidor não manda %; inventar
            // número seria mentira). Entra/sai suave, sem bounce;
            // reduzir movimento = só fade.
            AnimatedVisibility(
              refreshInFlight > 0,
              enter = fadeIn(tween(STANDARD, easing = Ease)) +
                if (reduceMotion) fadeIn(tween(QUICK, easing = Ease))
                else slideInVertically(tween(STANDARD, easing = Ease)) { -it / 2 },
              exit = fadeOut(tween(QUICK, easing = Ease)) +
                if (reduceMotion) fadeOut(tween(QUICK, easing = Ease))
                else slideOutVertically(tween(QUICK, easing = Ease)) { -it / 2 },
            ) {
              Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, ext.hairline),
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
                  .padding(horizontal = 12.dp, vertical = 4.dp)
                  .semantics { liveRegion = LiveRegionMode.Polite }
                  .testTag("refresh_in_progress_banner"),
              ) {
                Column {
                  Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                  ) {
                    CircularProgressIndicator(
                      Modifier.size(18.dp),
                      color = ext.tealAccent,
                      strokeWidth = 2.dp,
                    )
                    Text(
                      context.str(R.string.refresh_in_progress),
                      style = MaterialTheme.typography.bodyMedium,
                      fontWeight = FontWeight.SemiBold,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  LinearProgressIndicator(
                    Modifier.fillMaxWidth()
                      .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
                      .height(3.dp),
                    color = ext.tealAccent,
                    trackColor = ext.tealAccent.copy(alpha = 0.18f),
                  )
                }
              }
            }

            // Aviso de atualização do app: só fora da reunião (gate
            // fail-closed sem estado do PC); toque abre baixar/instalar.
            val meetingActiveForUpdate =
              currentState?.let {
                isMeetingActiveForUpdate(it.timeline.phase, it.timer.isRunning)
              }
            LaunchedEffect(meetingActiveForUpdate) {
              onMeetingActiveChange(meetingActiveForUpdate)
            }
            if (
              updateState != null &&
                canShowUpdateBanner(
                  meetingActive = meetingActiveForUpdate,
                  dismissedIdentity = updateState.dismissedIdentity,
                  offer = updateState.offer,
                )
            ) {
              UpdateBanner(
                state = updateState,
                onOpen = onOpenUpdateOffer,
                onDismiss = onDismissUpdateOffer,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
              )
            }

          }
            Box(Modifier.fillMaxSize()) {
              when {
                pairing ->
                  Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                  ) {
                    CircularProgressIndicator(color = ext.tealAccent)
                    Spacer(Modifier.height(16.dp))
                    Text(
                      context.str(R.string.pairing_in_progress),
                      style = MaterialTheme.typography.titleMedium,
                    )
                  }

                error != null ->
                  Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                  ) {
                    Text(
                      error.orEmpty(),
                      style = MaterialTheme.typography.titleMedium,
                      fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(16.dp))
                    // Reconectar sem re-parear: se era só o PC
                    // reiniciando/atualizando, a sessão guardada volta
                    // sozinha; se expirou, o erro permanece e o QR é o
                    // caminho (bloco 36).
                    Button(
                      onClick = {
                        api.forceReconnect()
                        scope.launch { revalidateSession() }
                      },
                      shape = RoundedCornerShape(PanelRadius.button),
                      modifier = Modifier.heightIn(min = 48.dp).testTag("error_reconnect_button"),
                    ) {
                      Text(context.str(R.string.reconnect_now))
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                      onClick = onScanNewQr,
                      shape = RoundedCornerShape(PanelRadius.button),
                      modifier = Modifier.heightIn(min = 48.dp).testTag("error_scan_qr_button"),
                    ) {
                      Icon(Icons.Rounded.QrCodeScanner, null)
                      Spacer(Modifier.width(8.dp))
                      Text(context.str(R.string.scan_new_qr))
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                      onClick = onChangePc,
                      shape = RoundedCornerShape(PanelRadius.button),
                      modifier = Modifier.heightIn(min = 48.dp).testTag("error_change_pc_button"),
                    ) {
                      Text(context.str(R.string.change_pc))
                    }
                  }

                currentState == null ->
                  Column(
                    Modifier.fillMaxSize().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                  ) {
                    repeat(3) {
                      ShimmerBox(
                        modifier = Modifier
                          .fillMaxWidth()
                          .height(96.dp)
                          .clip(RoundedCornerShape(PanelRadius.card))
                      )
                    }
                    Text(
                      context.str(R.string.connecting_pc),
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }

                else -> {
                  // Troca de aba instantânea: AnimatedContent mantinha
                  // duas abas pesadas compostas = lag nos cliques da nav.
                  run {
                    val current = tab
                    when (current) {
                      NativeTab.HOME ->
                        HomeTab(
                          s = currentState,
                          clock = liveClock,
                          canOperate = canOperate,
                          post = stablePost,
                          onOpenWeek = openWeek,
                          onOpenSong = openSong,
                          calendarJson = calendarJson,
                          scheduledZeroAtMs = scheduledZeroAtMs,
                          onSchedule = scheduleStable,
                          onNotice = stableNotice,
                          onOpenLowerSheet = openLower,
                          onOpenQrManager = openQrManager,
                          onOpenSpeakerTimer = openSpeakerTimer,
                          pendingPosts = pendingPosts,
                          refreshBusy = refreshInFlight > 0,
                          isTablet = isTablet,
                          bottomPadding = barsInset,
                          topPadding = topInset,
                          goTab = goTabStable,
                        )

                      NativeTab.TIMELINE ->
                        TimelineTab(
                          s = currentState,
                          clock = liveClock,
                          canOperate = canOperate,
                          isTablet = isTablet,
                          onOpenWeek = openWeek,
                          pendingPosts = pendingPosts,
                          bottomPadding = barsInset,
                          topPadding = topInset,
                          calendarJson = calendarJson,
                          scheduledZeroAtMs = scheduledZeroAtMs,
                          onSchedule = scheduleStable,
                          post = stablePost,
                        )

                      NativeTab.MEDIA ->
                        MediaTab(
                          s = currentState,
                          clock = liveClock,
                          canOperate = canOperate,
                          host = host,
                          isTablet = isTablet,
                          isLandscape = isLandscape,
                          bottomPadding = barsInset,
                          topPadding = topInset,
                          canUndo = undoPrev != null && canOperate,
                          onUndo = stableUndo,
                          reduceTransparency = reduceTransparency,
                          post = stablePost,
                          operatePost = stableOperatePost,
                          onNotice = stableNotice,
                          onOpenSong = openSong,
                          focusMediaKey = searchFocusMediaKey,
                          focusSongNumber = searchFocusSongNumber,
                          focusSongOccurrence = searchFocusSongOccurrence,
                          focusNonce = searchFocusNonce,
                          isRefreshing = pullRefreshing,
                          onPullRefresh = ::onPullRefresh,
                          pullRefreshEnabled = previewState == null,
                          pullRefreshStatus = pullRefreshStatus,
                        )

                      NativeTab.PARTS ->
                        PartsTab(
                          s = currentState,
                          canOperate = canOperate,
                          isTablet = isTablet,
                          onOpenWeek = openWeek,
                          bottomPadding = barsInset,
                          topPadding = topInset,
                          canUndo = undoPrev != null && canOperate,
                          onUndo = stableUndo,
                          onNotice = stableNotice,
                          operatePost = stableOperatePost,
                          reduceTransparency = reduceTransparency,
                          isLandscape = isLandscape,
                          actionBarMaxWidth = partsFooterSplit?.actionBarMaxWidth ?: 440.dp,
                          onActionBarHeight = actionBarHeightStable,
                          focusPartId = searchFocusPartId,
                          focusNonce = searchFocusNonce,
                          isRefreshing = pullRefreshing,
                          onPullRefresh = ::onPullRefresh,
                          pullRefreshEnabled = previewState == null,
                          pullRefreshStatus = pullRefreshStatus,
                          post = stablePost,
                        )

                      NativeTab.MORE ->
                        MoreTab(
                          s = currentState,
                          session = session,
                          host = host,
                          onChangePc = onChangePc,
                          onScanNewQr = onScanNewQr,
                          post = stablePost,
                          onNotice = stableNotice,
                          onOpenWeek = openWeek,
                          onOpenSong = openSong,
                          onOpenSettings = openSettings,
                          onOpenLowerSheet = openLower,
                          onOpenQrManager = openQrManager,
                          bottomPadding = barsInset,
                          topPadding = topInset,
                          isPreview = previewState != null,
                          canOperate = canOperate,
                          onOpenHistory = openHistory,
                          onOpenReport = openReport,
                        )
                    }
                  }
                }
              }

              // Aviso transitório posicionado acima da barra "No ar".
              Box(
                Modifier
                  .align(Alignment.BottomCenter)
                  .fillMaxWidth()
                  .padding(horizontal = 16.dp)
                  .padding(bottom = barsInset + 78.dp), // acima da barra de ação (Exibir/Anterior), sem cobrir
                contentAlignment = Alignment.Center,
              ) {
                androidx.compose.animation.AnimatedVisibility(
                  visible = notice != null && lastNotice.isNotBlank(),
                  enter = fadeIn(tween(QUICK, easing = Ease)) +
                    slideInVertically(tween(STANDARD, easing = Ease)) { it / 2 },
                  exit = fadeOut(tween(QUICK, easing = Ease)) +
                    slideOutVertically(tween(QUICK, easing = Ease)) { it / 3 },
                ) {
                  val toastBg = MaterialTheme.colorScheme.inverseSurface
                  val toastFg = MaterialTheme.colorScheme.inverseOnSurface
                  val toastAction = ensureContrast(dynScheme.primary, toastBg, 4.5f)
                  val showUndo = undoPrev != null && canOperate
                  Surface(
                    shape = RoundedCornerShape(PanelRadius.button),
                    color = toastBg,
                    contentColor = toastFg,
                    border = BorderStroke(1.dp, toastFg.copy(alpha = 0.14f)),
                    modifier = Modifier
                      .widthIn(max = 520.dp)
                      .clickable { showNotice(null) }
                      .semantics { liveRegion = LiveRegionMode.Polite },
                    shadowElevation = 4.dp,
                  ) {
                    Row(
                      modifier = Modifier.heightIn(min = 48.dp),
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Text(
                        lastNotice,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                          .weight(1f, fill = false)
                          .padding(
                            start = 16.dp,
                            top = 12.dp,
                            bottom = 12.dp,
                            end = if (showUndo) 8.dp else 16.dp,
                          ),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        color = toastFg,
                      )
                      if (showUndo) {
                        TextButton(
                          onClick = stableUndo,
                          colors = ButtonDefaults.textButtonColors(contentColor = toastAction),
                          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                          modifier = Modifier
                            .padding(end = 6.dp)
                            .heightIn(min = 48.dp)
                            .testTag("toast_undo_button"),
                        ) {
                          Text(
                            stringResource(R.string.undo_action),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                          )
                        }
                      }
                    }
                  }
                }
              }

            // Barras flutuantes SOBRE o conteúdo (glass de verdade).
            Column(
              Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                // No ar/miniplayer/nav sempre acima do conteúdo e das
                // barras de ação das guias (Exibir etc.).
                .zIndex(3f)
                .animateContentSize(tween(STANDARD, easing = Ease))
                .onSizeChanged { barsInsetState.report(it.height, scope, insetJumpPx) }
                .testTag("floating_bars_column")
            ) {
            if (showNoAir && currentState != null) {
              // Tablet em Mídias/Partes: detalhe à direita (Mídias
              // 400 dp, Partes 380 dp) e Exibir na mesma linha do
              // No ar. Fórmula por guia: largura - rail 92 - respiros
              // 36 - painel. Piso adaptativo baixo (112): o piso de
              // 220 cobria o Exibir em tablet estreito (~700 dp) e
              // roubava o toque; abaixo de 160 dp úteis a barra sobe
              // p/ cima da linha do Exibir em vez de cobri-lo.
              val detailPaneWidth =
                when {
                  isTablet && tab == NativeTab.MEDIA -> 400.dp
                  isTablet && tab == NativeTab.PARTS -> 380.dp
                  else -> null
                }
              val noAirAvail =
                detailPaneWidth?.let { shellMaxWidth - 128.dp - it }
              val noAirLifted =
                (noAirAvail != null && noAirAvail < 160.dp) ||
                  partsFooterSplit?.noAirLifted == true
              val noAirMaxTarget =
                when {
                  partsFooterSplit != null -> partsFooterSplit.noAirMaxWidth
                  isLandscape && !isTablet -> 320.dp
                  noAirAvail != null ->
                    if (noAirLifted) 320.dp
                    else noAirAvail.coerceIn(112.dp, 420.dp)
                  useRail -> 420.dp
                  else -> 560.dp
                }
              // Sem `by`: largura animada lida só na fase de layout
              // (abaixo) — delegada, cada frame recompunha a tela
              // inteira ao trocar de guia no tablet/paisagem.
              val noAirMaxWidthState =
                animateDpAsState(
                  noAirMaxTarget,
                  tween(STANDARD, easing = Ease),
                  label = "noAirMaxWidth",
                )
              val barModifier =
                Modifier
                  .padding(horizontal = 12.dp)
                  // Mesma linha do Exibir: bottom 12 igual ao da barra
                  // de ação (sem navigationBarsPadding extra só aqui,
                  // que desalinhava as alturas); levantada, fica
                  // acima da barra pela altura MEDIDA dela (fonte
                  // grande cresce a barra; fixo 82 sobrepunha).
                  .padding(
                    top = 6.dp,
                    bottom = when {
                      noAirLifted -> noAirLiftedBottomPadding(partsActionBarHeight)
                      // Rail (sem pílula de abas embaixo): acima da
                      // nav transparente do sistema, inclusive em
                      // tablet com detalhe — antes esse caso ficava
                      // sem inset e sobrepunha botões/gesto.
                      useRail -> systemNavBottomPadding(minGap = 12.dp)
                      else -> 2.dp
                    },
                  )
                  .layout { measurable, constraints ->
                    val maxPx = noAirMaxWidthState.value.roundToPx()
                    val placeable =
                      measurable.measure(
                        constraints.copy(
                          maxWidth = minOf(constraints.maxWidth, maxPx),
                        )
                      )
                    layout(placeable.width, placeable.height) {
                      placeable.placeRelative(0, 0)
                    }
                  }
                  .align(if (useRail) Alignment.Start else Alignment.CenterHorizontally)
              val togglePause = {
                if (mediaOnAir(currentState)) {
                  val v = currentState.overlay.video
                  post(
                    "/api/video",
                    JSONObject().putAll(
                      "action" to if (v.playing) "pause" else "resume",
                      "sessionId" to v.sessionId,
                    ),
                    null,
                  )
                } else {
                  val running = currentState.timer.isRunning
                  post(
                    "/api/timer",
                    JSONObject().put("action", if (running) "pause" else "start"),
                    null,
                  )
                }
              }
              val hideLive = {
                if (mediaOnAir(currentState)) {
                  confirmHideLiveMedia = true
                } else {
                  post("/api/action", sceneBody("hide"), context.str(R.string.notice_hidden))
                }
              }
              // Troca MiniPlayer <-> No ar com fade + slide curto
              // (150 ms, Ease, sem bounce), sem remontar o resto.
              AnimatedContent(
                targetState = showMiniPlayer,
                transitionSpec = {
                  (fadeIn(tween(QUICK, easing = Ease)) +
                    slideInVertically(tween(QUICK, easing = Ease)) { it / 4 })
                    .togetherWith(
                      fadeOut(tween(QUICK, easing = Ease)) +
                        slideOutVertically(tween(QUICK, easing = Ease)) { it / 4 }
                    )
                },
                label = "miniPlayerNoAir",
                modifier = Modifier.align(
                  if (useRail) Alignment.Start else Alignment.CenterHorizontally
                ),
              ) { mini ->
                if (mini) {
                  MiniPlayerBar(
                    s = currentState,
                    host = host,
                    canOperate = canOperate,
                    clock = liveClock,
                    reduceTransparency = reduceTransparency,
                    onTogglePause = togglePause,
                    onHideLive = hideLive,
                    onSeek = { positionSeconds ->
                      post(
                        "/api/video",
                        JSONObject().putAll(
                          "action" to "seek",
                          "position" to positionSeconds,
                          "sessionId" to currentState.overlay.video.sessionId,
                        ),
                        null,
                      )
                    },
                    post = stablePost,
                    live = effectiveConnection != RemoteConnection.DOWN,
                    modifier = barModifier,
                  )
                } else {
                  PersistentNoAirBar(
                    state = currentState,
                    canOperate = canOperate,
                    clock = liveClock,
                    canUndo = undoPrev != null,
                    reduceTransparency = reduceTransparency,
                    onTogglePause = togglePause,
                    onHideLive = hideLive,
                    onUndo = stableUndo,
                    modifier = barModifier,
                    undoKey = undoRevision,
                    undoLabel = undoLabel,
                    host = host,
                    yearText =
                      calendarJson?.optJSONObject("calendar")?.optString("yearText")
                        ?.takeIf { it.isNotBlank() }
                        ?: calendarJson?.optString("yearText").orEmpty(),
                    onOpenControl = {
                      when {
                        currentState.overlay.activeSpeakerIndices.isNotEmpty() &&
                          !currentState.overlay.visible -> showLowerSheet = true
                        currentState.overlay.mode == "part" -> tab = NativeTab.PARTS
                        mediaOnAir(currentState) -> tab = NativeTab.MEDIA
                        else -> tab = NativeTab.HOME
                      }
                    },
                    post = stablePost,
                  )
                }
              }
            }

            if (!useRail) {
              FloatingTabBar(
                items = navItems,
                selectedIndex = NativeTab.entries.indexOf(tab),
                onSelect = selectTabIndex,
                reduceTransparency = reduceTransparency,
                modifier = Modifier
                  .padding(
                    start = 12.dp,
                    end = 12.dp,
                    top = 8.dp,
                    // Pílula acima da navegação transparente do
                    // sistema (gesto/botões), sem sobrepor.
                    bottom = systemNavBottomPadding(minGap = 10.dp),
                  )
                  .widthIn(max = 560.dp)
                  .align(Alignment.CenterHorizontally),
              )
            }
            }
            }
          }
        }

        if (showWeekSheet && currentState != null) {
          WeekSheet(
            currentState,
            canOperate,
            host,
            previewState != null,
            stableOperatePost,
            stableNotice,
            parentScope = scope,
            refreshBusy = refreshInFlight > 0,
          ) { showWeekSheet = false }
        }

        if (showSongSheet && currentState != null) {
          OpeningSongSheet(
            currentState,
            canOperate,
            host,
            previewState != null,
            stableOperatePost,
            stableNotice,
          ) { showSongSheet = false }
        }

        if (showLowerSheet && currentState != null) {
          LowerThirdSheet(
            s = currentState,
            canOperate = canOperate,
            post = stablePost,
            onNotice = stableNotice,
            onDismiss = { showLowerSheet = false },
          )
        }

        if (showQrManagerSheet && currentState != null) {
          QrManagerSheet(
            s = currentState,
            canOperate = canOperate,
            post = stablePost,
            onNotice = stableNotice,
            onDismiss = { showQrManagerSheet = false },
            initialQrId = qrFocusId,
          )
        }

        if (showSettingsSheet) {
          val connLabel =
            when (effectiveConnection) {
              RemoteConnection.LIVE -> context.str(R.string.seal_live)
              RemoteConnection.POLLING -> context.str(R.string.seal_polling)
              RemoteConnection.DOWN -> context.str(R.string.seal_no_connection)
              RemoteConnection.CONNECTING -> context.str(R.string.seal_connecting)
            }
          RemoteSettingsInfoSheet(
            host = host,
            state = currentState,
            session = session,
            connectionLabel = connLabel,
            isPreview = previewState != null,
            canOperate = canOperate,
            post = stablePost,
            themeChoice = themeChoice,
            onSelectTheme = onSelectTheme,
            languageChoice = languageChoice,
            onSelectLanguage = onSelectLanguage,
            liveNotifEnabled = liveNotifEnabled,
            onToggleLiveNotif = ::setLiveNotif,
            reduceTransparency = reduceTransparency,
            onToggleReduceTransparency = { enabled ->
              scope.launch { prefs.setReduceTransparency(enabled) }
            },
            keepScreenOn = keepScreenOn,
            onToggleKeepScreenOn = { enabled ->
              scope.launch { prefs.setKeepScreenOn(enabled) }
            },
            vibrateOnTimerEnd = vibrateOnTimerEnd,
            onToggleVibrateOnTimerEnd = { enabled ->
              scope.launch { prefs.setVibrateOnTimerEnd(enabled) }
              // Pulso de teste ao ligar (bloco 39); prévia não vibra.
              if (enabled && previewState == null) vibrateTestPulse(context)
            },
            volumeKeysPartNav = volumeKeysPartNav,
            onToggleVolumeKeysPartNav = { enabled ->
              scope.launch { prefs.setVolumeKeysPartNav(enabled) }
            },
            onScanNewQr = onScanNewQr,
            onChangePc = onChangePc,
            onDismiss = { showSettingsSheet = false },
            updateState = updateState,
            onSelectUpdateChannel = onSelectUpdateChannel,
            onToggleUpdateWifiOnly = onToggleUpdateWifiOnly,
            onCheckUpdateNow = onCheckUpdateNow,
            onOpenUpdateOffer = {
              showSettingsSheet = false
              onOpenUpdateOffer()
            },
            onRefreshInstallPermission = onRefreshInstallPermission,
          )
        }

        // Vibração opt-in ao zerar (bloco 39): folha invisível que
        // lê o tick do timer; prévia nunca vibra.
        TimerEndVibrationObserver(
          state = currentState,
          clock = liveClock,
          enabled = vibrateOnTimerEnd,
          isPreview = previewState != null,
        )

        if (showSearchSheet && currentState != null) {
          LocalCommandPaletteSheet(
            state = currentState,
            canOperate = canOperate,
            recentIds = recentSearchIds,
            onSelect = { item ->
              // Ação ao vivo: só operar e SEMPRE com confirmação
              // (bloco 39) — tocar no item não executa nada ainda.
              if (item.target.isLiveAction) {
                if (!canOperate) return@LocalCommandPaletteSheet
                showSearchSheet = false
                // Ocultar mídia no ar usa o diálogo que já existe
                // no resto do app (parar vídeo nomeado).
                if (item.target is LocalSearchTarget.TriggerHideLive &&
                  mediaOnAir(currentState)
                ) {
                  confirmHideLiveMedia = true
                } else {
                  // Congela alvo/ação/texto AGORA (bloco 39,
                  // críticos): SSE/tick com o diálogo aberto não
                  // troca o que a pessoa está confirmando.
                  val cueTarget =
                    if (item.target is LocalSearchTarget.TriggerNextCue) {
                      nextCueTarget(currentState)
                    } else {
                      null
                    }
                  val detail =
                    when (item.target) {
                      LocalSearchTarget.TriggerNextCue ->
                        when {
                          cueTarget == null -> context.str(R.string.next_cue_unavailable)
                          currentState.settings.nextCueBehavior == "air" ->
                            context.str(R.string.next_cue_air, cueTarget.title)
                          else -> context.str(R.string.next_cue_prepare, cueTarget.title)
                        }
                      LocalSearchTarget.TriggerHideLive ->
                        context.str(R.string.search_confirm_hide_body)
                      LocalSearchTarget.TriggerShowCover ->
                        context.str(R.string.search_confirm_cover_body)
                      LocalSearchTarget.TriggerToggleTimer ->
                        context.str(
                          if (currentState.timer.isRunning) {
                            R.string.search_confirm_timer_pause_body
                          } else {
                            R.string.search_confirm_timer_start_body
                          }
                        )
                      else -> ""
                    }
                  pendingLiveSearch =
                    FrozenLiveSearch(
                      item = item,
                      detail = detail,
                      nextCuePartId = cueTarget?.id,
                      timerAction = if (currentState.timer.isRunning) "pause" else "start",
                      coverDisplay =
                        currentState.settings.coverDisplayMode.ifBlank { "cover-yeartext" },
                    )
                }
                return@LocalCommandPaletteSheet
              }
              recentSearchIds =
                (listOf(item.id) + recentSearchIds.filterNot { it == item.id }).take(6)
              showSearchSheet = false
              when (val target = item.target) {
                // Navegação pura com destaque LOCAL do item: nunca
                // põe nada no ar nem seleciona no PC (bloco 39).
                is LocalSearchTarget.OpenPart -> {
                  searchFocusPartId = target.partId
                  searchFocusNonce++
                  tab = NativeTab.PARTS
                }
                is LocalSearchTarget.OpenMedia -> {
                  searchFocusMediaKey = target.itemKey
                  searchFocusSongNumber = -1
                  searchFocusNonce++
                  tab = NativeTab.MEDIA
                }
                is LocalSearchTarget.OpenSong ->
                  if (target.isOpening) {
                    // Só o cântico inicial atual abre a folha dele.
                    showSongSheet = true
                  } else {
                    // Sentinela/meio/fim: Mídias com destaque.
                    searchFocusMediaKey = ""
                    searchFocusSongNumber = target.songNumber
                    searchFocusSongOccurrence = target.occurrence
                    searchFocusNonce++
                    tab = NativeTab.MEDIA
                  }
                is LocalSearchTarget.OpenQr -> {
                  qrFocusId = target.qrId
                  showQrManagerSheet = true
                }
                LocalSearchTarget.OpenSpeakerTimer -> showSpeakerTimer = true
                LocalSearchTarget.OpenLowerThirds -> showLowerSheet = true
                LocalSearchTarget.OpenSettings -> showSettingsSheet = true
                LocalSearchTarget.OpenReport -> showReportSheet = true
                LocalSearchTarget.OpenHistory -> showHistorySheet = true
                LocalSearchTarget.OpenOverlayPreview -> showOverlayPreview = true
                LocalSearchTarget.OpenWeekPicker -> showWeekSheet = true
                else -> Unit
              }
            },
            onDismiss = { showSearchSheet = false },
          )
        }

        // Confirmação de ação ao vivo da busca, com alvo congelado.
        val pendingLive = pendingLiveSearch
        if (pendingLive != null && currentState != null) {
          val confirmEnabled =
            frozenLiveConfirmEnabled(
              pendingLive,
              nextCueTarget(currentState)?.id,
            )
          val haptics = LocalHapticFeedback.current
          AlertDialog(
            onDismissRequest = { pendingLiveSearch = null },
            title = { LocalizedSheetContent(context) { Text(pendingLive.item.title) } },
            text = {
              LocalizedSheetContent(context) {
              Text(
                context.str(R.string.search_confirm_body, pendingLive.detail) +
                  if (!confirmEnabled && pendingLive.nextCuePartId != null) {
                    "\n\n" + context.str(R.string.search_confirm_changed)
                  } else {
                    ""
                  }
              )
              }
            },
            confirmButton = {
              LocalizedSheetContent(context) {
              Button(
                enabled = confirmEnabled,
                onClick = {
                  pendingLiveSearch = null
                  // Háptico só ao confirmar (bloco 39, críticos).
                  haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                  recentSearchIds =
                    (listOf(pendingLive.item.id) +
                      recentSearchIds.filterNot { it == pendingLive.item.id }).take(6)
                  // Gate fresco: papel pode ter caído com o diálogo
                  // aberto; post() também barra só-ver.
                  if (session?.canOperate == true) {
                    when (pendingLive.item.target) {
                      LocalSearchTarget.TriggerNextCue ->
                        post(
                          "/api/action",
                          JSONObject().put("action", "nextCue"),
                          pendingLive.item.title,
                        )
                      LocalSearchTarget.TriggerHideLive ->
                        post(
                          "/api/action",
                          sceneBody("hide"),
                          context.str(R.string.notice_hidden),
                        )
                      LocalSearchTarget.TriggerShowCover ->
                        post(
                          "/api/action",
                          sceneBody("cover", coverDisplay = pendingLive.coverDisplay),
                          context.str(R.string.notice_cover_on_air),
                        )
                      LocalSearchTarget.TriggerToggleTimer ->
                        post(
                          "/api/timer",
                          JSONObject().put("action", pendingLive.timerAction),
                          null,
                        )
                      else -> Unit
                    }
                  }
                },
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = ext.wine,
                    contentColor = bestOnColor(ext.wine),
                  ),
                modifier =
                  Modifier.heightIn(min = 48.dp).testTag("search_live_confirm_button"),
              ) {
                Text(context.str(R.string.search_confirm_action))
              }
              }
            },
            dismissButton = {
              LocalizedSheetContent(context) {
              TextButton(
                onClick = { pendingLiveSearch = null },
                modifier = Modifier.heightIn(min = 48.dp),
              ) {
                Text(context.str(R.string.common_cancel))
              }
              }
            },
          )
        }

        if (showHistorySheet && currentState != null) {
          MeetingHistorySheet(
            s = currentState,
            host = host,
            onDismiss = { showHistorySheet = false },
            isPreview = previewState != null,
            canOperate = canOperate,
          )
        }

        if (showOverlayPreview && currentState != null) {
          MiniOverlayMaximizedDialog(
            state = currentState,
            host = host,
            clock = liveClock,
            yearText =
              calendarJson?.optJSONObject("calendar")?.optString("yearText")
                ?.takeIf { it.isNotBlank() }
                ?: calendarJson?.optString("yearText").orEmpty(),
            canOperate = canOperate,
            reduceTransparency = reduceTransparency,
            onTogglePause = {
              if (mediaOnAir(currentState)) {
                val v = currentState.overlay.video
                post(
                  "/api/video",
                  JSONObject().putAll(
                    "action" to if (v.playing) "pause" else "resume",
                    "sessionId" to v.sessionId,
                  ),
                  null,
                )
              } else {
                post(
                  "/api/timer",
                  JSONObject().put(
                    "action",
                    if (currentState.timer.isRunning) "pause" else "start",
                  ),
                  null,
                )
              }
            },
            onHideLive = {
              if (mediaOnAir(currentState)) {
                confirmHideLiveMedia = true
              } else {
                post("/api/action", sceneBody("hide"), context.str(R.string.notice_hidden))
              }
            },
            onOpenControl = {
              when {
                currentState.overlay.activeSpeakerIndices.isNotEmpty() &&
                  !currentState.overlay.visible -> showLowerSheet = true
                currentState.overlay.mode == "part" -> tab = NativeTab.PARTS
                mediaOnAir(currentState) -> tab = NativeTab.MEDIA
                else -> tab = NativeTab.HOME
              }
            },
            post = if (canOperate) stablePost else null,
            onDismiss = { showOverlayPreview = false },
          )
        }

        if (showReportSheet && currentState != null) {
          MeetingReportSheet(
            s = currentState,
            host = host,
            onDismiss = { showReportSheet = false },
          )
        }

        if (showSpeakerTimer && currentState != null) {
          SpeakerTimerOverlay(
            s = currentState,
            clock = liveClock,
            canOperate = canOperate,
            restoreKeepScreenOn = keepScreenOn,
            post = stablePost,
            onClose = { showSpeakerTimer = false },
          )
        }

        // Volume físico p/ partes (bloco 40): modalOpen COMPLETO —
        // SheetVisibility conta toda folha com sheetCap (semana,
        // cântico, lower, QR, editores, checklist, tutorial, update,
        // histórico, relatório, busca, configurações) + estados
        // explícitos + só-temporizador + confirmações. Prévia posta
        // direto; ar só abre confirmação congelada. Sem alvo, o
        // handler devolve a tecla ao volume do aparelho.
        VolumeKeysPartNavEffect(
          enabled = volumeKeysPartNav,
          canOperate = canOperate,
          modalOpen =
            volumeModalOpen(
              sheetOpenCount = SheetVisibility.openCount,
              week = showWeekSheet,
              song = showSongSheet,
              settings = showSettingsSheet,
              lower = showLowerSheet,
              qrManager = showQrManagerSheet,
              search = showSearchSheet,
              speakerTimer = showSpeakerTimer,
              history = showHistorySheet,
              report = showReportSheet,
              pendingLiveSearch = pendingLiveSearch != null,
              pendingVolumeConfirm = pendingVolumeCue != null,
              confirmHideLiveMedia = confirmHideLiveMedia,
              overlayPreview = showOverlayPreview,
            ),
          isPreview = previewState != null,
          currentState = currentState,
          onPreviewCue = { action ->
            val notice =
              when (action.direction) {
                VolumeCueDirection.NEXT ->
                  context.str(R.string.next_cue_prepared_notice, action.targetTitle)
                VolumeCueDirection.PREVIOUS ->
                  context.str(R.string.volume_keys_prev_prepared_notice, action.targetTitle)
              }
            post("/api/action", action.payload, notice)
          },
          onAirCue = { action -> pendingVolumeCue = action },
        )

        // Rótulo público da reunião p/ o widget (sem IP/token);
        // prévia nunca grava.
        val widgetMeetingLabel = currentState?.meeting?.label.orEmpty()
        LaunchedEffect(widgetMeetingLabel, previewState != null) {
          if (previewState == null && widgetMeetingLabel.isNotBlank()) {
            SalaoWidgetProvider.noteMeetingLabel(context, widgetMeetingLabel)
          }
        }

        val pendingVolume = pendingVolumeCue
        if (pendingVolume != null && currentState != null) {
          val volumeHaptics = LocalHapticFeedback.current
          val confirmEnabled = volumeCueConfirmEnabled(pendingVolume, currentState)
          AlertDialog(
            onDismissRequest = { pendingVolumeCue = null },
            title = { LocalizedSheetContent(context) { Text(stringResource(R.string.volume_keys_confirm_title)) } },
            text = {
              LocalizedSheetContent(context) {
              Text(
                context.str(
                  if (pendingVolume.direction == VolumeCueDirection.NEXT)
                    R.string.volume_keys_confirm_next_body
                  else R.string.volume_keys_confirm_prev_body,
                  pendingVolume.targetTitle,
                ) +
                  if (!confirmEnabled) {
                    "\n\n" + context.str(R.string.volume_keys_confirm_changed)
                  } else {
                    ""
                  }
              )
              }
            },
            confirmButton = {
              LocalizedSheetContent(context) {
              Button(
                onClick = {
                  // Revalida o alvo congelado no toque: alvo mudou,
                  // não põe outra parte no ar.
                  val fresh = state
                  if (fresh != null && volumeCueConfirmEnabled(pendingVolume, fresh)) {
                    pendingVolumeCue = null
                    volumeHaptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    val notice =
                      when (pendingVolume.direction) {
                        VolumeCueDirection.NEXT ->
                          context.str(R.string.next_cue_on_air_notice, pendingVolume.targetTitle)
                        VolumeCueDirection.PREVIOUS ->
                          context.str(
                            R.string.volume_keys_prev_on_air_notice,
                            pendingVolume.targetTitle,
                          )
                      }
                    post("/api/action", pendingVolume.payload, notice)
                  }
                },
                enabled = confirmEnabled,
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = ext.wine,
                    contentColor = bestOnColor(ext.wine),
                  ),
                modifier = Modifier.heightIn(min = 48.dp).testTag("volume_cue_confirm_button"),
              ) {
                Text(stringResource(R.string.volume_keys_confirm_action))
              }
              }
            },
            dismissButton = {
              LocalizedSheetContent(context) {
              TextButton(
                onClick = { pendingVolumeCue = null },
                modifier = Modifier.heightIn(min = 48.dp),
              ) {
                Text(stringResource(R.string.common_cancel))
              }
              }
            },
          )
        }

        if (confirmHideLiveMedia && currentState != null) {
          val hideHaptics = LocalHapticFeedback.current
          val liveTitle =
            currentState.overlay.video.title.ifBlank { context.str(R.string.phase_media) }
          AlertDialog(
            onDismissRequest = { confirmHideLiveMedia = false },
            title = { LocalizedSheetContent(context) { Text(stringResource(R.string.media_hide_confirm_title)) } },
            text = { LocalizedSheetContent(context) { Text(stringResource(R.string.media_hide_confirm_body, liveTitle)) } },
            confirmButton = {
              LocalizedSheetContent(context) {
              Button(
                onClick = {
                  confirmHideLiveMedia = false
                  // Háptico só ao confirmar (bloco 39, críticos).
                  hideHaptics.performHapticFeedback(HapticFeedbackType.LongPress)
                  post(
                    "/api/video",
                    JSONObject().put("action", "stop"),
                    context.str(R.string.notice_hidden),
                  )
                },
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = ext.wine,
                    contentColor = bestOnColor(ext.wine),
                  ),
                modifier = Modifier.heightIn(min = 48.dp).testTag("confirm_hide_media_button"),
              ) {
                Text(stringResource(R.string.home_hide))
              }
              }
            },
            dismissButton = {
              LocalizedSheetContent(context) {
              TextButton(
                onClick = { confirmHideLiveMedia = false },
                modifier = Modifier.heightIn(min = 48.dp),
              ) {
                Text(stringResource(R.string.common_cancel))
              }
              }
            },
          )
        }
      }
      }
    }
  }
}

internal fun applyLocalPreviewAction(
  cur: RemoteState,
  path: String,
  body: JSONObject,
): RemoteState {
  val action = body.optString("action")
  return when (path) {
    "/api/timer" ->
      when (action) {
        // Otimista completo (bloco 25): elapsedMillis/startedAt junto,
        // senão zerar/ajustar só aparecia quando o SSE voltava.
        "start", "pause", "reset", "setDuration", "adjust", "displayMode" ->
          cur.copy(
            timer = optimisticTimer(
              cur.timer, action,
              value = body.optInt("value", cur.timer.durationSeconds),
              mode = body.optString("value", cur.timer.displayMode),
            )
          )
        "autoCover" ->
          cur.copy(timer = cur.timer.copy(autoCover = body.optBoolean("value", cur.timer.autoCover)))
        else -> cur
      }
    "/api/action" ->
      when (action) {
        "hide" -> cur.copy(overlay = cur.overlay.copy(visible = false))
        "cover" ->
          cur.copy(
            overlay = cur.overlay.copy(
              visible = true,
              mode = "cover",
              coverDisplay = body.optString("coverDisplay", cur.overlay.coverDisplay),
            )
          )
        "timer" -> cur.copy(overlay = cur.overlay.copy(visible = true, mode = "timer"))
        // Reiniciar otimista (bloco 23): sem isto a UI esperava o SSE
        // (segundos em polling). SSE reconcilia o resto.
        "timelineReset" -> cur.copy(timeline = cur.timeline.copy(
          phase = "idle", activeItemId = "", expectedItemId = "",
          selectedItemId = cur.timeline.schedule
            .firstOrNull { it.raw.optBoolean("defaultSelected") }?.id ?: "",
          pendingPartId = "", sessionId = "", pendingCoverAt = "",
          insertionReturnItemId = "", insertionInsertedItemId = "",
          elapsedSeconds = 0, completedSeconds = 0, segmentElapsedSeconds = 0,
          completedItemIds = emptyList(), actualCompletedSeconds = 0))
        "qr" -> {
          // Otimista com o resource do corpo (bloco 28): a barra No ar
          // e o gerenciador já mostram o QR certo antes do SSE.
          val res = body.optJSONObject("resource")
          cur.copy(
            overlay = cur.overlay.copy(
              visible = true,
              mode = "qr",
              resource = if (res == null) cur.overlay.resource else com.example.core.RemoteResource(
                label = res.optString("label"),
                title = res.optString("title"),
                subtitle = res.optString("subtitle"),
                url = res.optString("url"),
                caption = res.optString("caption"),
              ),
            )
          )
        }
        "select" ->
          cur.copy(overlay = cur.overlay.copy(selectedPartId = body.optString("partId", cur.overlay.selectedPartId)))
        "part" -> {
          val partId = body.optString("partId", cur.overlay.selectedPartId)
          cur.copy(overlay = cur.overlay.copy(visible = true, mode = "part", activePartId = partId, selectedPartId = partId))
        }
        "nextCue" -> {
          val target = com.example.core.nextCueTarget(cur)
          if (target == null) cur
          else if (cur.settings.nextCueBehavior == "air")
            cur.copy(
              overlay = cur.overlay.copy(
                visible = true, mode = "part",
                activePartId = target.id, selectedPartId = target.id,
                activeSpeakerIndices = emptyList(),
              )
            )
          else cur.copy(overlay = cur.overlay.copy(selectedPartId = target.id))
        }
        else -> cur
      }
    "/api/speaker" ->
      when (action) {
        "toggle" -> {
          val idx = body.optInt("index", -1)
          val next =
            if (idx in cur.overlay.activeSpeakerIndices) cur.overlay.activeSpeakerIndices - idx
            else if (idx >= 0) cur.overlay.activeSpeakerIndices + idx
            else cur.overlay.activeSpeakerIndices
          cur.copy(
            overlay = cur.overlay.copy(
              visible = if (next.isNotEmpty()) true else cur.overlay.visible,
              mode = if (next.isNotEmpty()) "speaker" else cur.overlay.mode,
              activeSpeakerIndices = next,
            )
          )
        }
        "set" -> {
          val arr = body.optJSONArray("indices")
          val next = buildList {
            if (arr != null) for (i in 0 until arr.length()) add(arr.optInt(i))
          }
          cur.copy(
            overlay = cur.overlay.copy(
              visible = if (next.isNotEmpty()) true else cur.overlay.visible,
              mode = if (next.isNotEmpty()) "speaker" else cur.overlay.mode,
              activeSpeakerIndices = next,
            )
          )
        }
        "update" -> {
          val idx = body.optInt("index", -1)
          val list = cur.overlay.speakers.toMutableList()
          while (list.size <= idx && idx >= 0) list.add(RemoteSpeaker("", "", false, JSONObject()))
          if (idx in list.indices) {
            list[idx] = list[idx].copy(
              name = body.optString("name", list[idx].name),
              description = body.optString("description", list[idx].description),
              showDescription = body.optBoolean("showDescription", list[idx].showDescription),
            )
          }
          cur.copy(overlay = cur.overlay.copy(speakers = list))
        }
        "layout" ->
          cur.copy(
            settings = cur.settings.copy(
              speakerSlotCount = body.optInt("speakerSlotCount", cur.settings.speakerSlotCount),
              lowerThirdLayout = body.optString("lowerThirdLayout", cur.settings.lowerThirdLayout),
              lowerThirdLongName = body.optString("lowerThirdLongName", cur.settings.lowerThirdLongName),
              lowerThirdTwoLayout = body.optString("lowerThirdTwoLayout", cur.settings.lowerThirdTwoLayout),
            )
          )
        else -> cur
      }
    "/api/state" -> {
      val ov = body.optJSONObject("overlay") ?: return cur
      val res = ov.optJSONObject("resource")
      val nextResource =
        if (res != null) {
          RemoteResource(
            label = res.optString("label"),
            title = res.optString("title"),
            subtitle = res.optString("subtitle"),
            url = res.optString("url"),
            caption = res.optString("caption"),
          )
        } else cur.overlay.resource
      cur.copy(
        overlay = cur.overlay.copy(
          resource = nextResource,
          resourceTitle = nextResource.title.ifBlank { cur.overlay.resourceTitle },
          studyMaterialIndex = ov.optInt("studyMaterialIndex", cur.overlay.studyMaterialIndex),
        )
      )
    }
    "/api/weekend-opening-song" -> applyOpeningSongChoice(cur, body.optInt("number", 0))
    "/api/meeting-type" ->
      cur.copy(settings = cur.settings.copy(meetingMode = body.optString("mode", cur.settings.meetingMode)))
    "/api/settings" -> {
      val s = body.optJSONObject("settings") ?: body
      val st = cur.settings
      val customItems = s.optJSONArray("qrCustomItems")?.let { arr ->
        buildList {
          for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
              QrCustomItem(
                id = o.optString("id"),
                label = o.optString("label"),
                title = o.optString("title"),
                subtitle = o.optString("subtitle"),
                url = o.optString("url"),
                caption = o.optString("caption"),
              )
            )
          }
        }
      } ?: st.qrCustomItems
      // Bloco 37 (AI Studio bloco 1): as 11 chaves restantes da
      // allowlist remota também otimistas — todas as 24 de
      // REMOTE_SETTINGS_KEYS sem esperar o eco do SSE. Array vazio
      // em qrPartIds limpa; chave ausente preserva o valor atual.
      val qrPartIds = s.optJSONArray("qrPartIds")?.let { arr ->
        buildList {
          for (i in 0 until arr.length()) {
            arr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
          }
        }
      } ?: st.qrPartIds
      cur.copy(
        settings = st.copy(
          meetingMode = s.optString("meetingMode", st.meetingMode),
          coverSourceMidweek = s.optString("coverSourceMidweek", st.coverSourceMidweek),
          coverSourceWeekend = s.optString("coverSourceWeekend", st.coverSourceWeekend),
          coverDisplayMode = s.optString("coverDisplayMode", st.coverDisplayMode),
          coverYearTextEnabled = s.optBoolean("coverYearTextEnabled", st.coverYearTextEnabled),
          coverYearTextDelaySeconds = s.optInt("coverYearTextDelaySeconds", st.coverYearTextDelaySeconds),
          lowerThirdTwoLayout = s.optString("lowerThirdTwoLayout", st.lowerThirdTwoLayout),
          nextCueBehavior = s.optString("nextCueBehavior", st.nextCueBehavior),
          autoCoverDelaySeconds = s.optInt("autoCoverDelaySeconds", st.autoCoverDelaySeconds),
          qrPanelEnabled = s.optBoolean("qrPanelEnabled", st.qrPanelEnabled),
          qrInPartEnabled = s.optBoolean("qrInPartEnabled", st.qrInPartEnabled),
          qrSelectionMode = s.optString("qrSelectionMode", st.qrSelectionMode),
          qrDisplayMode = s.optString("qrDisplayMode", st.qrDisplayMode),
          qrPartIds = qrPartIds,
          timelineEnabled = s.optBoolean("timelineEnabled", st.timelineEnabled),
          timelineAutomatic = s.optBoolean("timelineAutomatic", st.timelineAutomatic),
          timelineAutoPrepare = s.optBoolean("timelineAutoPrepare", st.timelineAutoPrepare),
          timelineAutoStartOnHide = s.optBoolean("timelineAutoStartOnHide", st.timelineAutoStartOnHide),
          timelineTimerStepEnabled = s.optBoolean("timelineTimerStepEnabled", st.timelineTimerStepEnabled),
          timelineOpeningSeconds = s.optInt("timelineOpeningSeconds", st.timelineOpeningSeconds),
          openingCommentsSeconds = s.optInt("openingCommentsSeconds", st.openingCommentsSeconds),
          closingCommentsSeconds = s.optInt("closingCommentsSeconds", st.closingCommentsSeconds),
          timelinePacingToleranceSeconds = s.optInt("timelinePacingToleranceSeconds", st.timelinePacingToleranceSeconds),
          timelinePacingWarningSeconds = s.optInt("timelinePacingWarningSeconds", st.timelinePacingWarningSeconds),
          qrCustomItems = customItems,
        )
      )
    }
    "/api/program" -> {
      val meeting = cur.meeting ?: return cur
      val dispObj = body.optJSONObject("display")
      val studyObj = body.optJSONObject("study")
      val qrObj = body.optJSONObject("qr")
      fun parseDisplay(base: RemotePartDisplay): RemotePartDisplay =
        if (dispObj == null) base
        else RemotePartDisplay(
          title = dispObj.optBoolean("title", base.title),
          duration = dispObj.optBoolean("duration", base.duration),
          detail = dispObj.optBoolean("detail", base.detail),
          image = dispObj.optBoolean("image", base.image),
          qr = dispObj.optBoolean("qr", base.qr),
          study = dispObj.optBoolean("study", base.study),
        )
      when (action) {
        "add" -> {
          val id = "custom-${meeting.program.size + 1}"
          val disp = parseDisplay(RemotePartDisplay())
          val newPart = RemotePart(
            id = id,
            number = meeting.program.size + 1,
            title = body.optString("title"),
            section = body.optString("section", "PROGRAMA"),
            sectionKey = "living",
            durationLabel = body.optString("duration"),
            durationSeconds = 0,
            detail = body.optString("detail"),
            imagePath = body.optString("imageUrl"),
            imageSourceUrl = body.optString("imageUrl"),
            videoUrl = "",
            videoPoster = "",
            editorialOrder = (meeting.program.size + 1) * 100.0,
            display = disp,
            study = RemotePartStudy(
              book = studyObj?.optString("book").orEmpty(),
              subject = studyObj?.optString("context").orEmpty(),
              title = studyObj?.optString("title").orEmpty(),
            ),
            resourceCustom = qrObj?.optBoolean("custom", false) == true,
            resourceTitle = qrObj?.optString("title").orEmpty(),
            resourceSubtitle = qrObj?.optString("subtitle").orEmpty(),
            resourceUrl = qrObj?.optString("url").orEmpty(),
            resourceCaption = qrObj?.optString("caption").orEmpty(),
            raw = body,
          )
          cur.copy(
            meeting = meeting.copy(program = meeting.program + newPart),
            settings = cur.settings.copy(
              partQrIds = if (disp.qr) cur.settings.partQrIds + id else cur.settings.partQrIds,
              partImageHiddenIds = if (!disp.image) cur.settings.partImageHiddenIds + id else cur.settings.partImageHiddenIds,
              partStudyDetailsIds = if (disp.study) cur.settings.partStudyDetailsIds + id else cur.settings.partStudyDetailsIds,
            ),
          )
        }
        "update" -> {
          val id = body.optString("id")
          var nextDisp = RemotePartDisplay()
          val nextProg = meeting.program.map { part ->
            if (part.id != id) part
            else {
              val disp = parseDisplay(part.display)
              nextDisp = disp
              part.copy(
                title = body.optString("title", part.title),
                section = body.optString("section", part.section),
                durationLabel = body.optString("duration", part.durationLabel),
                detail = body.optString("detail", part.detail),
                imagePath = body.optString("imageUrl", part.imagePath),
                imageSourceUrl = body.optString("imageUrl", part.imageSourceUrl),
                display = disp,
                study = if (studyObj != null) part.study.copy(
                  book = studyObj.optString("book", part.study.book),
                  subject = studyObj.optString("context", part.study.subject),
                  title = studyObj.optString("title", part.study.title),
                ) else part.study,
                resourceCustom = qrObj?.optBoolean("custom", part.resourceCustom) ?: part.resourceCustom,
                resourceTitle = qrObj?.optString("title", part.resourceTitle) ?: part.resourceTitle,
                resourceSubtitle = qrObj?.optString("subtitle", part.resourceSubtitle) ?: part.resourceSubtitle,
                resourceUrl = qrObj?.optString("url", part.resourceUrl) ?: part.resourceUrl,
                resourceCaption = qrObj?.optString("caption", part.resourceCaption) ?: part.resourceCaption,
              )
            }
          }
          val qrIds = cur.settings.partQrIds.filterNot { it == id } + if (nextDisp.qr) listOf(id) else emptyList()
          val imgHidden = cur.settings.partImageHiddenIds.filterNot { it == id } + if (!nextDisp.image) listOf(id) else emptyList()
          val studyIds = cur.settings.partStudyDetailsIds.filterNot { it == id } + if (nextDisp.study) listOf(id) else emptyList()
          cur.copy(
            meeting = meeting.copy(program = nextProg),
            settings = cur.settings.copy(
              partQrIds = qrIds,
              partImageHiddenIds = imgHidden,
              partStudyDetailsIds = studyIds,
            ),
          )
        }
        "delete" -> {
          val id = body.optString("id")
          cur.copy(
            meeting = meeting.copy(program = meeting.program.filterNot { it.id == id }),
            overlay = cur.overlay.copy(
              selectedPartId = if (cur.overlay.selectedPartId == id) "" else cur.overlay.selectedPartId,
              activePartId = if (cur.overlay.activePartId == id) "" else cur.overlay.activePartId,
            ),
          )
        }
        else -> cur
      }
    }
    "/api/video" -> {
      val v = cur.overlay.video
      when (action) {
        "play" -> {
          val sid = body.optString("sourceId", body.optString("id"))
          val mType = body.optString("type", "video")
          val isImg = mType.equals("image", ignoreCase = true)
          cur.copy(
            overlay = cur.overlay.copy(
              visible = true,
              mode = "video",
              video = v.copy(
                url = body.optString("url", v.url),
                poster = body.optString("poster", v.poster),
                sourceId = sid,
                sessionId = "preview-video-$sid",
                title = body.optString("title", v.title),
                mediaType = mType,
                playing = !isImg,
                desiredPlaying = !isImg,
                // Título atômico (igual servidor): imagem já nasce
                // com título na 1ª exibição, sem esperar o SSE.
                showTitle = isImg && body.optBoolean("showTitle", false),
                currentTimeSeconds = 0.0,
                durationSeconds = body.optDouble("duration", 0.0),
                sectionKey = body.optString("sectionKey", "media"),
                status = if (isImg) "ready" else "playing",
              ),
            )
          )
        }
        "stop" ->
          cur.copy(
            overlay = cur.overlay.copy(
              visible = if (cur.overlay.mode == "video") false else cur.overlay.visible,
              video = v.copy(
                url = "",
                sourceId = "",
                sessionId = "",
                title = "",
                playing = false,
                desiredPlaying = false,
                showTitle = false,
                currentTimeSeconds = 0.0,
                durationSeconds = 0.0,
                status = "idle",
              ),
            )
          )
        "pause" -> cur.copy(overlay = cur.overlay.copy(video = v.copy(playing = false, desiredPlaying = false)))
        "resume" -> cur.copy(overlay = cur.overlay.copy(video = v.copy(playing = true, desiredPlaying = true)))
        "seek" ->
          cur.copy(
            overlay = cur.overlay.copy(
              video = v.copy(
                currentTimeSeconds = body.optDouble("position", v.currentTimeSeconds)
                  .coerceIn(0.0, v.durationSeconds.coerceAtLeast(0.0))
              )
            )
          )
        "volume" ->
          cur.copy(overlay = cur.overlay.copy(video = v.copy(volume = body.optInt("volume", v.volume).coerceIn(0, 100))))
        "setTitle" ->
          cur.copy(overlay = cur.overlay.copy(video = v.copy(showTitle = body.optBoolean("visible", false))))
        else -> cur
      }
    }
    else -> cur
  }
}

private tailrec fun Context.findActivity(): Activity? =
  when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
  }

