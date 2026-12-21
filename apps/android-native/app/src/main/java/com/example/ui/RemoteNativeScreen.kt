package com.example.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.List
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import com.example.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.RemoteMediaItem
import com.example.core.RemotePart
import com.example.core.RemoteSession
import com.example.core.RemoteState
import com.example.core.RemoteTimelineSegment
import com.example.core.OverlaySnapshot
import com.example.core.PacingKind
import com.example.core.customTimerSeconds
import com.example.core.lowerBatchSetBody
import com.example.core.lowerLayoutBody
import com.example.core.lowerPositionsBody
import com.example.core.meetingTimeToday
import com.example.core.overlaySnapshot
import com.example.core.pacingInfo
import com.example.core.pendingAutomation
import com.example.core.scheduledCountdownSeconds
import com.example.core.speakerHasContent
import com.example.core.speakerSlotIndices
import com.example.core.timerOvertimeSeconds
import com.example.core.undoSteps
import com.example.core.meetingIsWeekend
import com.example.core.mediaCanDelete
import com.example.core.mediaDeleteBody
import com.example.core.findSavedMedia
import com.example.network.RemoteApi
import com.example.data.DeviceStorage
import com.example.network.RemoteApiException
import com.example.network.AndroidSessionCookieStore
import com.example.network.RemoteConnection
import com.example.network.TargetResolver
import com.example.system.LiveTimerService
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.shell.FloatingBackButton
import com.example.ui.shell.FloatingRail
import com.example.ui.shell.FloatingTabBar
import com.example.ui.shell.FloatingTabItem
import com.example.ui.shell.FloatingTopBar
import com.example.ui.theme.PanelRadius
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/**
 * Remote 100% NATIVO (Compose), sem WebView: consome a mesma API do
 * /remote web (que fica só como reserva no navegador). Fluxo, estados e
 * animações fiéis ao painel/remote: suaves, sem bounce (easing monotônico
 * 175/310–410ms), ativo sólido × pré-selecionado tracejado, selecionar ≠
 * atualizar, só-ver sem botão morto.
 */
private val Ease = CubicBezierEasing(0.24f, 1f, 0.4f, 1f)
private const val QUICK = 175
private const val STANDARD = 340

private enum class NativeTab(val label: String, val icon: ImageVector) {
  HOME("Início", Icons.Rounded.Home),
  TIMELINE("Timeline", Icons.Rounded.Timeline),
  MEDIA("Mídias", Icons.Rounded.Image),
  PARTS("Partes", Icons.Rounded.List),
  MORE("Mais", Icons.Rounded.MoreHoriz),
}

private fun sectionColor(key: String, ext: com.example.ui.theme.MeetingPanelColors): Color =
  when {
    key.contains("minist", true) || key.contains("ministry", true) -> ext.ministry
    key.contains("life", true) || key.contains("vida", true) || key.contains("living", true) -> ext.wine
    key.contains("song", true) || key.contains("cantico", true) || key.contains("cântico", true) -> ext.ministry
    else -> ext.treasures
  }

private fun songLabel(number: Int, title: String): String {
  val clean = title.replace(Regex("^Cântico\\s+$number\\.?\\s*"), "").trim()
  return if (clean.isBlank()) "Cântico $number" else "Cântico $number. $clean"
}

private fun phaseLabel(phase: String): String =
  when (phase) {
    "running" -> "Em andamento"
    "waiting" -> "Aguardando"
    "complete" -> "Concluída"
    "idle" -> "Antes de começar"
    "media" -> "Mídia no ar"
    else -> phase
  }

private fun hexColor(hex: String, fallback: Color): Color =
  runCatching { Color(android.graphics.Color.parseColor(hex.trim())) }.getOrDefault(fallback)

private fun blend(c: Color, target: Color, amount: Float): Color = Color(
  red = c.red + (target.red - c.red) * amount,
  green = c.green + (target.green - c.green) * amount,
  blue = c.blue + (target.blue - c.blue) * amount,
)

/** Igual mediaOnAir() do remote web: URL residual após ocultar não é "no ar". */
private fun mediaOnAir(s: RemoteState): Boolean {
  val ov = s.overlay
  return ov.visible && (ov.mode == "video" || ov.mode == "image") &&
    ov.video.url.isNotBlank() && ov.video.sessionId.isNotBlank() &&
    ov.video.status !in setOf("idle", "ended", "error")
}

private fun fmt(sec: Int): String {
  val s = kotlin.math.abs(sec)
  return "%d:%02d".format(s / 60, s % 60)
}

private fun JSONObject.putAll(vararg pairs: Pair<String, Any?>): JSONObject {
  pairs.forEach { (k, v) -> if (v != null) put(k, v) }
  return this
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun RemoteNativeScreen(
  targetUrl: String,
  host: String,
  isPairing: Boolean,
  onChangePc: () -> Unit,
  onScanNewQr: () -> Unit,
  // Só p/ preview/print em teste (Robolectric): estado falso, sem rede.
  previewState: RemoteState? = null,
) {
  val api = remember(host) { RemoteApi() }
  val scope = rememberCoroutineScope()
  var state by remember(host) { mutableStateOf(previewState) }
  var lastStateJson by remember(host) { mutableStateOf<JSONObject?>(null) }
  var session by
    remember(host) {
      mutableStateOf(
        if (previewState != null)
          RemoteSession.parse(org.json.JSONObject("{\"ok\":true,\"role\":\"operate\"}"))
        else null
      )
    }
  var pairing by remember(host) { mutableStateOf(isPairing) }
  var error by remember(host) { mutableStateOf<String?>(null) }
  var notice by remember { mutableStateOf<String?>(null) }
  // Bloco 7: pending (posts em voo), undo de cena/lower (6 s, como o web),
  // calendário p/ horário da reunião e temporizador programado deste aparelho.
  var pendingPosts by remember { mutableIntStateOf(0) }
  var undoPrev by remember { mutableStateOf<OverlaySnapshot?>(null) }
  var calendarJson by remember(host) { mutableStateOf<JSONObject?>(null) }
  var scheduledZeroAtMs by remember { mutableLongStateOf(0L) }
  val undoDoneLabel = stringResource(R.string.undo_done)
  var tab by remember { mutableStateOf(NativeTab.HOME) }
  val connection by api.connection.collectAsState()
  val canOperate = session?.canOperate == true
  val effectiveConnection =
    if (previewState != null) RemoteConnection.LIVE else connection
  val haptics = LocalHapticFeedback.current
  val postMutex = remember { Mutex() }
  val context = LocalContext.current
  val prefs = remember(context) { DeviceStorage(context.applicationContext) }
  val liveNotifEnabled by
    remember(prefs) { prefs.liveNotificationEnabled }.collectAsState(initial = false)
  val reduceTransparency by
    remember(prefs) { prefs.reduceTransparency }.collectAsState(initial = false)
  val notifPermissionLauncher =
    androidx.activity.compose.rememberLauncherForActivityResult(
      androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
      if (granted) {
        runCatching { LiveTimerService.start(context, host, state?.meeting?.label.orEmpty()) }
      } else {
        LiveTimerService.stop(context)
        scope.launch { prefs.setLiveNotificationEnabled(false) }
        notice = "Permissão de notificação negada — timer ao vivo desligado."
      }
    }

  fun setLiveNotif(enabled: Boolean) {
    if (previewState != null) return
    scope.launch { prefs.setLiveNotificationEnabled(enabled) }
    if (enabled) {
      if (
        android.os.Build.VERSION.SDK_INT >= 33 &&
          androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.POST_NOTIFICATIONS,
          ) != android.content.pm.PackageManager.PERMISSION_GRANTED
      ) {
        notifPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        return
      }
      runCatching { LiveTimerService.start(context, host, state?.meeting?.label.orEmpty()) }
    } else {
      LiveTimerService.stop(context)
    }
  }

  // Notificação do timer ligada ao remote nativo: entra com a sessão,
  // sai ao deixar a tela (nunca roda fora da reunião).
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

  // Revalidação de sessão/papel: entrada, reconexão, a cada 60 s e após
  // 401/403 numa ação. Rede fora mantém a sessão; 401/403 confirmado ou
  // expiração encerra p/ a tela de novo QR. Papel trocado no PC reflete
  // sem sair do app.
  val sessionMutex = remember { Mutex() }
  suspend fun revalidateSession() {
    if (previewState != null || pairing) return
    sessionMutex.withLock {
    api.fetchSession(host)
      .onSuccess { fresh ->
        val expires = fresh.expiresAtEpochSec
        if (expires != null && expires * 1000 <= System.currentTimeMillis()) {
          session = null
          error = "Sessão expirada. Gere um novo QR no PC para parear de novo."
          return@onSuccess
        }
        val before = session
        session = fresh
        if (error != null) error = null
        if (before != null && before.canOperate != fresh.canOperate) {
          notice =
            if (fresh.canOperate) "Papel atualizado: agora você pode operar."
            else "Papel atualizado: agora é somente leitura."
        }
      }
      .onFailure { e ->
        if (e is RemoteApiException && e.isUnauthorized) {
          session = null
          error = "Sessão expirada ou revogada no PC. Gere um novo QR para parear de novo."
        }
        // Falha de rede: mantém sessão/papel atuais, SSE/polling reconecta.
      }
    }
  }

  fun post(path: String, body: JSONObject, okMsg: String? = null) {
    if (effectiveConnection == RemoteConnection.DOWN) {
      notice = "Sem conexão com o PC — ação não enviada."
      return
    }
    if (!canOperate) {
      notice = "Somente leitura neste aparelho."
      return
    }
    val prev = state?.let { overlaySnapshot(it) }
    pendingPosts++
    scope.launch {
      try {
        postMutex.withLock {
          if (previewState != null) {
            if (okMsg != null) {
              notice = okMsg
              undoPrev = if (path in setOf("/api/action", "/api/speaker")) prev else null
            }
            return@withLock
          }
          api.post(host, path, body)
            .onSuccess {
              if (okMsg != null) {
                notice = okMsg
                undoPrev = if (path in setOf("/api/action", "/api/speaker")) prev else null
              }
            }
            .onFailure {
              notice = it.message ?: "Falha de conexão"
              undoPrev = null
              if (it is RemoteApiException && it.isUnauthorized) revalidateSession()
            }
        }
      } finally {
        pendingPosts = (pendingPosts - 1).coerceAtLeast(0)
      }
    }
  }

  // POST com resultado p/ editores operar (semana/cântico/mídia): mesma
  // trava de conexão/papel do post(), mas a sheet só fecha no sucesso.
  suspend fun operatePost(path: String, body: JSONObject, timeoutMs: Long): Result<com.example.network.RemoteResponse> {
    if (effectiveConnection == RemoteConnection.DOWN) {
      return Result.failure(RemoteApiException(0, "down", "Sem conexão com o PC — ação não enviada."))
    }
    if (!canOperate) {
      return Result.failure(RemoteApiException(403, "viewOnly", "Somente leitura neste aparelho."))
    }
    if (previewState != null) return Result.success(com.example.network.RemoteResponse(200, JSONObject()))
    return postMutex.withLock {
      api.post(host, path, body, timeoutMs).onFailure {
        if (it is RemoteApiException && it.isUnauthorized) revalidateSession()
      }
    }
  }
  var showWeekSheet by remember { mutableStateOf(false) }
  var showSongSheet by remember { mutableStateOf(false) }

  // Pareamento nativo: claim direto na API (sem página /pair na WebView).
  LaunchedEffect(host, targetUrl) {
    if (previewState != null) return@LaunchedEffect
    if (isPairing) {
      pairing = true
      val token =
        targetUrl.substringAfter("token=", "").substringBefore("&").trim()
      if (token.isEmpty()) {
        error = "Código de pareamento ausente. Gere um novo QR no PC."
        pairing = false
        return@LaunchedEffect
      }
      api.claimPair(host, token)
        .onSuccess {
          session = it
          pairing = false
          error = null
        }
        .onFailure {
          pairing = false
          error = it.message ?: "Não foi possível parear. Gere um novo QR no PC."
        }
    }
  }

  LaunchedEffect(host, pairing, error) {
    if (previewState != null || pairing || error != null) return@LaunchedEffect
    launch {
      while (true) {
        revalidateSession()
        delay(60_000)
      }
    }
    api.events(host).collect { json ->
      if (json.optString("_event") == "video") {
        // Telemetria: funde posição/volume no state atual (transporte vivo).
        val cur = lastStateJson
        val tel = json.optJSONObject("video")
        if (cur != null && tel != null) {
          val v = cur.optJSONObject("overlay")?.optJSONObject("video")
          if (v != null && tel.optString("sessionId").let { it.isEmpty() || it == v.optString("sessionId") }) {
            tel.keys().forEach { k -> v.put(k, tel.opt(k)) }
            state = RemoteState.parse(cur)
          }
        }
        return@collect
      }
      lastStateJson = json
      state = RemoteState.parse(json)
    }
  }

  var wasDown by remember(host) { mutableStateOf(false) }
  LaunchedEffect(connection) {
    if (previewState != null) return@LaunchedEffect
    when (connection) {
      RemoteConnection.DOWN -> wasDown = true
      RemoteConnection.LIVE, RemoteConnection.POLLING ->
        if (wasDown) {
          wasDown = false
          revalidateSession()
        }
      RemoteConnection.CONNECTING -> Unit
    }
  }

  LaunchedEffect(notice, undoPrev) {
    if (notice != null) {
      delay(if (undoPrev != null) 6000 else 3200)
      notice = null
      undoPrev = null
    }
  }
  // Calendário (horário da reunião do hub) p/ programar o temporizador.
  LaunchedEffect(host, session, pairing) {
    if (previewState != null || pairing || session == null) return@LaunchedEffect
    api.fetchJson(host, "/api/calendar").onSuccess { calendarJson = it }
  }
  // Programado: dispara quando faltar a duração configurada p/ zerar no
  // horário; cancela sozinho se a reunião já começou/passou 2 min (web).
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
        post("/api/timer", JSONObject().put("action", "start"), "Temporizador contando")
        return@LaunchedEffect
      }
      delay(1000)
    }
  }

  val baseExt = LocalMeetingPanelColors.current
  // Paleta viva da publicação/semana (servidor), igual applyMeetingTheme do
  // painel: --teal vira month-accent, linha/borda month-line(-soft), título
  // month-title. Transição animada ao trocar de semana/congregação.
  val pub = state?.meeting?.theme
  val dark = baseExt.isDark
  fun pubColor(hex: String?, fallback: Color, darkBlend: Float): Color {
    val c = hexColor(hex.orEmpty(), fallback)
    return if (dark) blend(c, Color.White, darkBlend) else c
  }
  val monthAccentTarget = pubColor(pub?.accent, baseExt.monthAccent, 0.27f)
  val monthLineTarget = pubColor(pub?.line, baseExt.monthLine, 0.27f)
  val monthTitleTarget = pubColor(pub?.title, baseExt.monthTitle, 0.46f)
  val monthAccent by animateColorAsState(monthAccentTarget, tween(STANDARD, easing = Ease), label = "monthAccent")
  val monthLine by animateColorAsState(monthLineTarget, tween(STANDARD, easing = Ease), label = "monthLine")
  val monthTitle by animateColorAsState(monthTitleTarget, tween(STANDARD, easing = Ease), label = "monthTitle")
  val accentSoft = pubColor(pub?.accentSoft, baseExt.monthLineSoft, 0f)
    .let { if (dark) blend(it, Color(0xFF202526), 0.48f) else it }
  val lineSoft = pubColor(pub?.lineSoft, baseExt.monthLineSoft, 0f)
    .let { if (dark) blend(it, Color(0xFF202526), 0.5f) else it }
  val ext = baseExt.copy(
    tealAccent = monthAccent, treasures = if (dark) monthAccent else monthAccent,
    hairline = lineSoft, monthTitle = monthTitle, monthLine = monthLine,
    monthAccent = monthAccent, monthLineSoft = lineSoft,
    monthSoft = pubColor(pub?.soft, baseExt.monthSoft, 0f),
  )
  val baseScheme = MaterialTheme.colorScheme
  val dynScheme = baseScheme.copy(
    primary = monthAccent,
    onPrimary = if (monthAccent.luminance() > 0.55f) Color(0xFF292929) else Color.White,
    primaryContainer = accentSoft, onPrimaryContainer = monthTitle,
    outline = lineSoft,
  )
  CompositionLocalProvider(LocalMeetingPanelColors provides ext) {
  MaterialTheme(colorScheme = dynScheme) {
  BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
  val isTablet = maxWidth >= 600.dp
  Row(Modifier.fillMaxSize()) {
  if (isTablet) {
    // Tablet/paisagem: rail pílula glass flutuante (thumb animado).
    Box(
      Modifier.fillMaxHeight().statusBarsPadding().navigationBarsPadding()
        .padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
      contentAlignment = Alignment.Center,
    ) {
      FloatingRail(
        items = NativeTab.entries.map { FloatingTabItem(it.label, it.icon) },
        selectedIndex = NativeTab.entries.indexOf(tab),
        onSelect = { tab = NativeTab.entries[it] },
        reduceTransparency = reduceTransparency,
      )
    }
  }
  Column(
    Modifier.weight(1f).fillMaxSize().statusBarsPadding()
  ) {
    // Top bar transparente/flutuante (Astryx/Muse): voltar redondo IG +
    // pílula glass com título/host; sem barra opaca colada na borda.
    FloatingTopBar(
      title = state?.meeting?.label?.ifBlank { "Meeting Panel" } ?: "Meeting Panel",
      subtitle = host,
      onBack = onChangePc,
      backContentDescription = stringResource(R.string.nav_back_cd),
      reduceTransparency = reduceTransparency,
      titleColor = ext.monthTitle,
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
    )
    // Selos do cabeçalho (papel/conexão/no ar), como as seals do /remote.
    Row(
      Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      val connLabel = when (effectiveConnection) {
        RemoteConnection.LIVE -> "Ao vivo"
        RemoteConnection.POLLING -> "Atualizando"
        RemoteConnection.DOWN -> "Sem conexão"
        RemoteConnection.CONNECTING -> "Conectando…"
      }
      Seal(connLabel, effectiveConnection != RemoteConnection.DOWN)
      if (session != null) Seal(if (canOperate) "Operação" else "Somente leitura", canOperate)
      val onAirLabel = state?.let { s ->
        when {
          mediaOnAir(s) -> "No ar: " + s.overlay.video.title.ifBlank { "mídia" }
          s.overlay.visible && s.overlay.mode == "part" -> "Parte no ar"
          s.overlay.visible && s.overlay.mode == "cover" -> "Capa no ar"
          s.overlay.visible && s.overlay.mode == "timer" -> "Temporizador no ar"
          s.overlay.activeSpeakerIndices.isNotEmpty() -> "Lower third no ar"
          s.overlay.visible -> "No ar"
          else -> "Nada no ar"
        }
      }
      if (onAirLabel != null) Seal(onAirLabel, state?.overlay?.visible == true)
      if (state?.rehearsal == true) Seal("ENSAIO", false)
      if (pendingPosts > 0) Seal(stringResource(R.string.pending_sending), true)
    }

    AnimatedVisibility(
      effectiveConnection == RemoteConnection.DOWN && state != null,
      enter = fadeIn(tween(QUICK, easing = Ease)),
      exit = fadeOut(tween(QUICK, easing = Ease)),
    ) {
      Surface(color = ext.wineSoft, modifier = Modifier.fillMaxWidth()) {
        Row(
          Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Sem conexão — ações pausadas, tentando de novo…", Modifier.weight(1f))
          TextButton(onClick = onChangePc) { Text("Trocar PC") }
        }
      }
    }

    Box(Modifier.weight(1f).fillMaxWidth()) {
      when {
        pairing ->
          Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            CircularProgressIndicator(color = ext.tealAccent)
            Spacer(Modifier.height(16.dp))
            Text("Pareando com o PC…", style = MaterialTheme.typography.titleMedium)
          }
        error != null ->
          Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            Text(error!!, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(16.dp))
            Button(onClick = onScanNewQr, shape = RoundedCornerShape(PanelRadius.button)) {
              Icon(Icons.Rounded.QrCodeScanner, null)
              Spacer(Modifier.width(8.dp))
              Text("Ler novo QR")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onChangePc, shape = RoundedCornerShape(PanelRadius.button)) {
              Text("Trocar PC")
            }
          }
        state == null ->
          Column(
            Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            repeat(3) {
              val a by
                animateFloatAsState(
                  0.35f,
                  tween(700, easing = Ease),
                  label = "skeleton",
                )
              Card(
                shape = RoundedCornerShape(PanelRadius.card),
                colors =
                  CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                  ),
                modifier = Modifier.fillMaxWidth().height(96.dp).alpha(a),
              ) {}
            }
            Text("Conectando ao PC…", color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        else -> {
          val s = state!!
          AnimatedContent(
            targetState = tab,
            transitionSpec = {
              (fadeIn(tween(STANDARD, easing = Ease)) +
                slideInVertically(tween(STANDARD, easing = Ease)) { it / 24 })
                .togetherWith(fadeOut(tween(QUICK, easing = Ease)))
            },
            label = "tab",
          ) { current ->
            when (current) {
              NativeTab.HOME ->
                HomeTab(
                  s, canOperate, ::post, { showWeekSheet = true }, { showSongSheet = true },
                  calendarJson, scheduledZeroAtMs,
                  { scheduledZeroAtMs = it }, { notice = it },
                ) { tab = it }
              NativeTab.TIMELINE -> TimelineTab(s, canOperate, ::post)
              NativeTab.MEDIA -> MediaTab(s, canOperate, host, isTablet, previewState != null, ::post, ::operatePost, { notice = it }) { showSongSheet = true }
              NativeTab.PARTS -> PartsTab(s, canOperate, ::post)
              NativeTab.MORE ->
                MoreTab(s, session, host, liveNotifEnabled, ::setLiveNotif, onChangePc, onScanNewQr, ::post, { showWeekSheet = true }, { showSongSheet = true })
            }
          }
        }
      }

      Box(Modifier.align(Alignment.BottomCenter).padding(16.dp)) {
      androidx.compose.animation.AnimatedVisibility(
        notice != null,
        enter = fadeIn(tween(QUICK, easing = Ease)) +
          slideInVertically(tween(STANDARD, easing = Ease)) { it / 2 },
        exit = fadeOut(tween(QUICK, easing = Ease)),
      ) {
        Surface(
          shape = RoundedCornerShape(PanelRadius.button),
          color = MaterialTheme.colorScheme.inverseSurface,
          shadowElevation = 6.dp,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
              notice.orEmpty(),
              Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp),
              color = MaterialTheme.colorScheme.inverseOnSurface,
            )
            if (undoPrev != null) {
              TextButton(
                onClick = {
                  val prev = undoPrev
                  val cur = state?.let { overlaySnapshot(it) }
                  undoPrev = null
                  notice = null
                  if (prev != null && cur != null) {
                    val steps = undoSteps(prev, cur)
                    steps.forEach { post(it.path, it.body, null) }
                    if (steps.isNotEmpty()) notice = undoDoneLabel
                  }
                }
              ) { Text(stringResource(R.string.undo_action), fontWeight = FontWeight.Bold) }
            }
          }
        }
      }
      }
    }

    if (showWeekSheet && state != null) {
      WeekSheet(state!!, canOperate, host, previewState != null, ::operatePost,
        { notice = it }) { showWeekSheet = false }
    }
    if (showSongSheet && state != null) {
      OpeningSongSheet(state!!, canOperate, host, previewState != null, ::operatePost,
        { notice = it }) { showSongSheet = false }
    }

    // Bottom bar pílula glass flutuante com thumb animado (só celular;
    // tablet usa o rail). Conteúdo nunca atrás dela.
    if (!isTablet) {
      FloatingTabBar(
        items = NativeTab.entries.map { FloatingTabItem(it.label, it.icon) },
        selectedIndex = NativeTab.entries.indexOf(tab),
        onSelect = { tab = NativeTab.entries[it] },
        reduceTransparency = reduceTransparency,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp).navigationBarsPadding(),
      )
    }
  }
  }
  }
  }
  }
}

@Composable
private fun Seal(label: String, active: Boolean) {
  val ext = LocalMeetingPanelColors.current
  val bg by animateColorAsState(
    if (active) ext.tealAccent.copy(alpha = 0.16f) else ext.wineSoft,
    tween(QUICK, easing = Ease), label = "seal",
  )
  Surface(shape = RoundedCornerShape(PanelRadius.pill), color = bg,
    border = BorderStroke(1.dp, ext.hairline)) {
    Row(
      Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(Modifier.size(7.dp).clip(RoundedCornerShape(50))
        .background(if (active) ext.tealAccent else ext.wine))
      Spacer(Modifier.width(6.dp))
      Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        overflow = TextOverflow.Ellipsis)
    }
  }
}

private typealias Poster = (String, JSONObject, String?) -> Unit

private fun sceneBody(kind: String, partId: String? = null, coverDisplay: String? = null) =
  JSONObject().putAll("action" to kind, "partId" to partId, "coverDisplay" to coverDisplay)

@Composable
private fun SectionTitle(text: String) {
  Text(
    text.uppercase(),
    style = MaterialTheme.typography.labelMedium,
    fontWeight = FontWeight.Bold,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
  )
}

@Composable
private fun PrimaryAction(label: String, sub: String, enabled: Boolean, onClick: () -> Unit) {
  val ext = LocalMeetingPanelColors.current
  Button(
    onClick = onClick,
    enabled = enabled,
    shape = RoundedCornerShape(PanelRadius.button),
    modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
  ) {
    Column(Modifier.weight(1f)) {
      Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
      if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall)
    }
    Icon(Icons.Rounded.PlayArrow, null, tint = MaterialTheme.colorScheme.onPrimary)
  }
}

private data class GuidedStep(val kind: String, val label: String, val sub: String, val enabled: Boolean = true)

/** Mesmo fluxo guiado do painel/remote web (guidedStepFor). */
private fun guidedStep(s: RemoteState): GuidedStep {
  val ov = s.overlay
  val tl = s.timeline
  val program = s.meeting?.program.orEmpty()
  val selected = program.firstOrNull { it.id == ov.selectedPartId } ?: program.firstOrNull()
  val partOnAir = ov.visible && ov.mode == "part"
  val timerOn = ov.visible && ov.mode == "timer"
  val coverOn = ov.visible && ov.mode == "cover"
  val mediaOn = mediaOnAir(s)
  if (s.meeting == null || program.isEmpty()) {
    return GuidedStep("week", "Escolher semana", "Nenhuma reunião carregada")
  }
  if (partOnAir) {
    if (selected != null && selected.id != ov.activePartId) {
      return GuidedStep("updatePart", "Atualizar parte", "Selecionada: ${selected.title}")
    }
    val idx = program.indexOfFirst { it.id == ov.activePartId }
    val after = program.getOrNull(idx + 1)
    return GuidedStep("hidePart", "Ocultar parte", after?.let { "Próxima: ${it.title}" } ?: "Fim do programa")
  }
  if (tl.phase == "complete") return GuidedStep("done", "Reunião concluída", "Linha do tempo encerrada", false)
  val hasTimerStep =
    s.settings.timelineTimerStepEnabled && tl.schedule.any { it.id == "pre-meeting-timer" }
  val openingSong = s.meeting.openingSong ?: s.meeting.songs.firstOrNull()
  val mediaStep =
    GuidedStep("media", "Iniciar mídia", openingSong?.title ?: "Sem cântico carregado")
  if (tl.phase == "idle") {
    if (hasTimerStep) {
      if (s.timer.isRunning) return mediaStep
      return if (timerOn) GuidedStep("startTimer", "Iniciar temporizador", "Contagem pré-reunião")
      else GuidedStep("showTimer", "Mostrar temporizador", "Antes do cântico inicial")
    }
    return if (coverOn) mediaStep else GuidedStep("cover", "Mostrar capa", mediaStep.sub)
  }
  if (tl.activeItemId == "pre-meeting-timer") {
    return if (tl.phase == "running") mediaStep
    else GuidedStep("startTimer", "Iniciar temporizador", "Contagem pré-reunião")
  }
  if (tl.phase == "waiting" && tl.schedule.firstOrNull { it.id == tl.activeItemId }?.kind == "song") {
    return if (coverOn) mediaStep else GuidedStep("cover", "Mostrar capa", mediaStep.sub)
  }
  if (tl.activeItemId == "opening-comments" && tl.phase != "running") {
    return GuidedStep("opening", "Iniciar comentários iniciais", "1 minuto")
  }
  val closingIdx = tl.schedule.indexOfFirst { it.id == "closing-comments" }
  val fromStudy =
    closingIdx > 0 && tl.schedule[closingIdx - 1].id == tl.activeItemId && tl.phase == "running"
  val closingUnlocked =
    closingIdx > 0 &&
      (tl.completedItemIds.contains(tl.schedule[closingIdx - 1].id) || fromStudy ||
        tl.activeItemId == "closing-comments" || tl.expectedItemId == "closing-comments")
  if (closingUnlocked && !(tl.activeItemId == "closing-comments" && tl.phase == "running")) {
    return GuidedStep(
      "closing",
      if (fromStudy) "Avançar para comentários finais" else "Iniciar comentários finais",
      "Depois do estudo bíblico",
    )
  }
  val expected = tl.schedule.firstOrNull { it.id == tl.expectedItemId }
  val active = tl.schedule.firstOrNull { it.id == tl.activeItemId }
  val songItem =
    when {
      expected?.kind == "song" -> expected
      active?.kind == "song" && tl.phase != "media" -> active
      else -> null
    }
  if (songItem != null && !mediaOn) {
    val song =
      s.meeting.songs.firstOrNull { it.number == songItem.number }
        ?: s.meeting.watchtowerSongs.firstOrNull { it.number == songItem.number }
    return GuidedStep("song", "Exibir mídia", song?.title ?: "Sem cântico carregado")
  }
  return GuidedStep(
    "part",
    "Mostrar próxima parte",
    selected?.title ?: "Nenhuma — fim do programa",
    enabled = selected != null,
  )
}

private fun runGuided(s: RemoteState, post: Poster) {
  val step = guidedStep(s)
  if (!step.enabled) return
  val program = s.meeting?.program.orEmpty()
  val selected = program.firstOrNull { it.id == s.overlay.selectedPartId } ?: program.firstOrNull()
  when (step.kind) {
    "showTimer" -> post("/api/action", sceneBody("timer"), "Temporizador no ar")
    "cover" -> post("/api/action", sceneBody("cover"), "Capa no ar")
    "startTimer" -> {
      val seconds =
        if (s.timer.preMeetingExplicit && s.timer.durationSeconds > 0) s.timer.durationSeconds
        else s.settings.timelineOpeningSeconds.coerceAtLeast(1)
      post("/api/timer", JSONObject().putAll("action" to "setDuration", "value" to seconds), null)
      post("/api/timer", JSONObject().put("action", "start"), "Temporizador contando")
    }
    "media", "song" -> {
      val seg =
        s.timeline.schedule.firstOrNull { it.id == s.timeline.expectedItemId && it.kind == "song" }
          ?: s.timeline.schedule.firstOrNull { it.id == s.timeline.activeItemId && it.kind == "song" }
      val song =
        if (seg != null)
          s.meeting?.songs?.firstOrNull { it.number == seg.number && it.occurrence == seg.occurrence }
            ?: s.meeting?.watchtowerSongs?.firstOrNull { it.number == seg.number }
            ?: s.meeting?.songs?.firstOrNull { it.number == seg.number }
        else s.meeting?.openingSong ?: s.meeting?.songs?.firstOrNull()
      if (song != null) {
        post(
          "/api/video",
          JSONObject().putAll(
            "action" to "play",
            "id" to song.id,
            "sourceId" to song.sourceId.ifBlank { song.id },
            "url" to song.url.ifBlank { song.videoUrl }, "title" to song.title,
            "poster" to song.poster, "duration" to song.durationSeconds, "sectionKey" to "song",
          ),
          song.title,
        )
      }
    }
    "opening" ->
      post("/api/action", JSONObject().put("action", "timelineOpeningStart"), "Comentários iniciais")
    "closing" ->
      post("/api/action", JSONObject().put("action", "timelineClosingStart"), "Comentários finais")
    "updatePart", "part" ->
      selected?.let { post("/api/action", sceneBody("part", it.id), "Parte no ar: ${it.title}") }
    "hidePart" -> {
      post("/api/action", sceneBody("hide"), "Ocultado")
      val idx = program.indexOfFirst { it.id == s.overlay.activePartId }
      program.getOrNull(idx + 1)?.let {
        post("/api/action", JSONObject().putAll("action" to "select", "partId" to it.id), null)
      }
    }
  }
}

@Composable
private fun HomeTab(
  s: RemoteState,
  canOperate: Boolean,
  post: Poster,
  onOpenWeek: () -> Unit,
  onOpenSong: () -> Unit,
  calendarJson: JSONObject? = null,
  scheduledZeroAtMs: Long = 0L,
  onSchedule: (Long) -> Unit = {},
  onNotice: (String) -> Unit = {},
  goTab: (NativeTab) -> Unit,
) {
  val ext = LocalMeetingPanelColors.current
  val ov = s.overlay
  val step = guidedStep(s)
  LazyColumn(
    Modifier.fillMaxSize().padding(horizontal = 16.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    item {
      // Week-bar do /remote: escolher semana/data/atípica + atualizar.
      Row(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = onOpenWeek,
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.weight(1.4f).heightIn(min = 52.dp),
        ) {
          Text(
            (s.meeting?.label?.ifBlank { "Escolher semana" } ?: "Escolher semana") + "  ⌄",
            maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold,
          )
        }
        OutlinedButton(
          onClick = {
            post("/api/refresh", com.example.core.refreshCurrentBody(s), "Programa atualizado.")
          },
          enabled = canOperate,
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.weight(1f).heightIn(min = 52.dp),
        ) { Text("Atualizar agora", maxLines = 1) }
      }
    }
    if (meetingIsWeekend(s)) {
      item { OpeningSongRow(s, onOpenSong) }
    }
    item {
      // Card "agora": o que está no ar, sem mentir estado.
      Card(
        shape = RoundedCornerShape(PanelRadius.card),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, ext.hairline),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
      ) {
        Column(Modifier.padding(16.dp)) {
          Text(
            "AGORA",
            style = MaterialTheme.typography.labelMedium,
            color = ext.tealAccent,
            fontWeight = FontWeight.Bold,
          )
          Text(
            when {
              mediaOnAir(s) -> ov.video.title.ifBlank { "Mídia no ar" }
              !ov.visible -> "Nada no ar"
              ov.mode == "cover" ->
                when (ov.coverDisplay) {
                  "yeartext" -> "Texto do ano"
                  "cover" -> "Capa"
                  else -> "Capa + texto do ano"
                }
              ov.mode == "part" ->
                s.meeting?.program?.firstOrNull { it.id == ov.activePartId }?.title ?: "Parte no ar"
              ov.mode == "timer" -> "Temporizador"
              ov.mode == "qr" -> "QR"
              ov.activeSpeakerIndices.isNotEmpty() -> "Lower third no ar"
              else -> ov.resourceTitle.ifBlank { "No ar" }
            },
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
          )
          Text(
            s.meeting?.label.orEmpty(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
          )
        }
      }
    }
    if (canOperate) {
      item {
        PrimaryAction(step.label, step.sub, step.enabled) {
          if (step.kind == "week") onOpenWeek() else runGuided(s, post)
        }
      }
      item { SectionTitle("Acionamento rápido") }
      item {
        // Capa/texto segmentado + parte/ocultar/temporizador/QR.
        val coverMode = ov.coverDisplay.ifBlank { s.settings.coverDisplayMode }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf(
              "cover-yeartext" to "Capa + texto",
              "cover" to "Capa",
              "yeartext" to "Texto do ano",
            )
            .forEach { (mode, label) ->
              FilterChip(
                selected = ov.visible && ov.mode == "cover" && coverMode == mode,
                onClick = {
                  if (ov.visible && ov.mode == "cover" && coverMode == mode) {
                    post("/api/action", sceneBody("hide"), "Ocultado")
                  } else {
                    post("/api/action", sceneBody("cover", coverDisplay = mode), label)
                  }
                },
                label = { Text(label) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
              )
            }
        }
      }
      item {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          val timerActive = ov.visible && ov.mode == "timer"
          val qrActive = ov.visible && ov.mode == "qr"
          OutlinedButton(
            onClick = { post("/api/action", sceneBody("timer"), "Temporizador no ar") },
            shape = RoundedCornerShape(PanelRadius.button),
            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
              containerColor = if (timerActive) ext.wine else Color.Transparent,
              contentColor = if (timerActive) Color.White else MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.weight(1.5f).heightIn(min = 48.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
          ) { Text("Temporizador", maxLines = 1, fontSize = 13.sp) }
          OutlinedButton(
            onClick = { post("/api/action", sceneBody("qr"), "QR no ar") },
            shape = RoundedCornerShape(PanelRadius.button),
            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
              containerColor = if (qrActive) ext.monthLine else Color.Transparent,
              contentColor = if (qrActive) Color.White else MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
          ) { Text("QR") }
          OutlinedButton(
            onClick = { post("/api/action", sceneBody("hide"), "Ocultado") },
            shape = RoundedCornerShape(PanelRadius.button),
            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
              containerColor = if (!ov.visible) Color(0xFF6F6B66) else Color.Transparent,
              contentColor = if (!ov.visible) Color.White else MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
          ) { Text("Ocultar") }
        }
      }
    } else {
      item {
        Card(shape = RoundedCornerShape(PanelRadius.card), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, LocalMeetingPanelColors.current.hairline), modifier = Modifier.fillMaxWidth()) {
          Text(
            "Somente leitura neste aparelho — peça o papel de operação no PC para controlar.",
            Modifier.padding(16.dp),
          )
        }
      }
    }
    item { TimerCard(s, canOperate, post, calendarJson, scheduledZeroAtMs, onSchedule) }
    item { LowerCard(s, canOperate, post, onNotice) }
    item {
      OutlinedButton(
        onClick = { goTab(NativeTab.TIMELINE) },
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
      ) { Text("Ver linha do tempo") }
      Spacer(Modifier.height(16.dp))
    }
  }
}

@Composable
private fun TimerCard(
  s: RemoteState,
  canOperate: Boolean,
  post: Poster,
  calendarJson: JSONObject? = null,
  scheduledZeroAtMs: Long = 0L,
  onSchedule: (Long) -> Unit = {},
) {
  var tick by remember { mutableIntStateOf(0) }
  LaunchedEffect(s.timer.isRunning, s.timer.remainingSeconds, s.timer.elapsedSeconds, s.timer.displayMode) {
    tick = 0
    while (s.timer.isRunning || s.timer.displayMode == "clock") {
      delay(250)
      tick++
    }
  }
  val t = s.timer
  val shown =
    remember(t, tick) {
      when {
        t.displayMode == "clock" -> {
          val now = java.time.LocalTime.now()
          "%02d:%02d".format(now.hour, now.minute)
        }
        t.displayMode == "stopwatch" -> fmt(t.elapsedSeconds + if (t.isRunning) tick / 4 else 0)
        else -> fmt((t.remainingSeconds - if (t.isRunning) tick / 4 else 0).coerceAtLeast(0))
      }
    }
  Card(shape = RoundedCornerShape(PanelRadius.card), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, LocalMeetingPanelColors.current.hairline), modifier = Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Text(
        if (t.displayMode == "stopwatch") "CRONÔMETRO" else "TEMPORIZADOR",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.Bold,
      )
      Text(shown, fontSize = 56.sp, fontWeight = FontWeight.Bold)
      val overtime = timerOvertimeSeconds(t, tick / 4)
      if (overtime > 0) {
        Text(
          stringResource(R.string.timer_overtime, fmt(overtime)),
          color = LocalMeetingPanelColors.current.wine,
          fontWeight = FontWeight.Bold,
          style = MaterialTheme.typography.titleMedium,
        )
      }
      if (t.displayMode != "clock" && t.durationSeconds > 0) {
        val frac =
          if (t.displayMode == "stopwatch")
            (t.elapsedSeconds.toFloat() / t.durationSeconds).coerceIn(0f, 1f)
          else
            (1f - t.remainingSeconds.toFloat() / t.durationSeconds).coerceIn(0f, 1f)
        LinearProgressIndicator(
          progress = { frac },
          modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
          color = LocalMeetingPanelColors.current.tealAccent,
          trackColor = LocalMeetingPanelColors.current.tealAccent.copy(alpha = 0.16f),
        )
      }
      if (canOperate) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf(1, 3, 5, 10).forEach { min ->
            FilterChip(
              selected = t.durationSeconds == min * 60,
              onClick = {
                post(
                  "/api/timer",
                  JSONObject().putAll(
                    "action" to "setDuration",
                    "value" to min * 60,
                    "explicit" to true,
                  ),
                  null,
                )
              },
              label = { Text("$min min", maxLines = 1) },
              modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            )
          }
        }
        // Minutos personalizados (1–180, igual timerMinutes do web).
        var customMin by remember { mutableStateOf("") }
        var customError by remember { mutableStateOf(false) }
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedTextField(
            customMin,
            { customMin = it.filter { c -> c.isDigit() }.take(3); customError = false },
            label = { Text(stringResource(R.string.timer_custom_label)) },
            isError = customError,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
          )
          OutlinedButton(
            onClick = {
              val seconds = customTimerSeconds(customMin)
              if (seconds == null) customError = true
              else
                post(
                  "/api/timer",
                  JSONObject().putAll("action" to "setDuration", "value" to seconds, "explicit" to true),
                  null,
                )
            },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.heightIn(min = 48.dp),
          ) { Text(stringResource(R.string.timer_custom_apply)) }
        }
        if (customError) {
          Text(
            stringResource(R.string.timer_custom_invalid),
            color = LocalMeetingPanelColors.current.wine,
            style = MaterialTheme.typography.bodySmall,
          )
        }
        // Programado p/ zerar no horário da reunião (hub/manual), se futuro.
        val meetingTime =
          remember(s.settings, calendarJson) {
            val cal = java.util.Calendar.getInstance()
            meetingTimeToday(s.settings, calendarJson, cal.get(java.util.Calendar.DAY_OF_WEEK) - 1)
          }
        val targetMs =
          remember(meetingTime) {
            meetingTime?.let { hhmm ->
              val cal = java.util.Calendar.getInstance()
              cal.set(java.util.Calendar.HOUR_OF_DAY, hhmm.take(2).toInt())
              cal.set(java.util.Calendar.MINUTE, hhmm.drop(3).toInt())
              cal.set(java.util.Calendar.SECOND, 0)
              cal.timeInMillis
            } ?: 0L
          }
        if (scheduledZeroAtMs > 0L) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              stringResource(
                R.string.timer_scheduled_note,
                meetingTime ?: "%02d:%02d".format(
                  java.util.Calendar.getInstance().apply { timeInMillis = scheduledZeroAtMs }
                    .get(java.util.Calendar.HOUR_OF_DAY),
                  java.util.Calendar.getInstance().apply { timeInMillis = scheduledZeroAtMs }
                    .get(java.util.Calendar.MINUTE),
                ),
              ),
              Modifier.weight(1f),
              style = MaterialTheme.typography.bodySmall,
            )
            TextButton(onClick = { onSchedule(0L) }) {
              Text(stringResource(R.string.timer_scheduled_cancel))
            }
          }
        } else if (meetingTime != null && targetMs > System.currentTimeMillis() && !t.isRunning) {
          OutlinedButton(
            onClick = { onSchedule(targetMs) },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
          ) { Text(stringResource(R.string.timer_schedule_later, meetingTime)) }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = {
              post(
                "/api/timer",
                JSONObject().putAll("action" to "adjust", "value" to -60, "explicit" to true),
                null,
              )
            },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 2.dp),
          ) { Text("−1m", maxLines = 1, fontSize = 13.sp) }
          Button(
            onClick = {
              post(
                "/api/timer",
                JSONObject().put("action", if (t.isRunning) "pause" else "start"),
                null,
              )
            },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.heightIn(min = 48.dp),
          ) {
            Icon(if (t.isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null)
            Text(if (t.isRunning) "Pausar" else "Iniciar")
          }
          OutlinedButton(
            onClick = {
              post(
                "/api/timer",
                JSONObject().putAll("action" to "adjust", "value" to 60, "explicit" to true),
                null,
              )
            },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 2.dp),
          ) { Text("+1m", maxLines = 1, fontSize = 13.sp) }
          OutlinedButton(
            onClick = { post("/api/timer", JSONObject().put("action", "reset"), null) },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 2.dp),
          ) { Text("Zerar", maxLines = 1, fontSize = 13.sp) }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf("timer" to "Temporizador", "stopwatch" to "Cronômetro", "clock" to "Relógio")
            .forEach { (mode, label) ->
              FilterChip(
                selected = t.displayMode == mode,
                onClick = {
                  post(
                    "/api/timer",
                    JSONObject().putAll("action" to "displayMode", "value" to mode),
                    null,
                  )
                },
                label = { Text(label) },
                modifier = Modifier.heightIn(min = 48.dp),
              )
            }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun LowerCard(s: RemoteState, canOperate: Boolean, post: Poster, onNotice: (String) -> Unit = {}) {
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  var editing by remember { mutableIntStateOf(-1) }
  var batch by remember { mutableStateOf<Set<Int>>(emptySet()) }
  var applyPosition by remember { mutableStateOf("center") }
  val slotIndices = speakerSlotIndices(s)
  val slots = slotIndices.map { s.overlay.speakers.getOrNull(it) }
  val needNameLabel = stringResource(R.string.lt_need_name)
  val layoutLabel = stringResource(R.string.lt_layout_saved)
  fun postLayout(slotCount: Int, layout: String, longName: String) =
    post("/api/speaker", lowerLayoutBody(slotCount, layout, longName), layoutLabel)
  Card(shape = RoundedCornerShape(PanelRadius.card), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, LocalMeetingPanelColors.current.hairline), modifier = Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
          "LOWER THIRDS",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.weight(1f),
        )
        // Visibilidade do conjunto (ltVisibilityBtn): no ar oculta tudo;
        // ocultas exibe seleção do lote ou a 1ª com nome.
        FilterChip(
          selected = s.overlay.activeSpeakerIndices.isNotEmpty(),
          enabled = canOperate,
          onClick = {
            if (s.overlay.activeSpeakerIndices.isNotEmpty()) {
              post("/api/speaker", JSONObject().putAll("action" to "set", "indices" to JSONArray()),
                "Lower thirds ocultadas")
            } else {
              val body = lowerBatchSetBody(s, batch)
              if (body == null) { onNotice(needNameLabel); editing = 0 }
              else post("/api/speaker", body, "Lower thirds no ar")
            }
          },
          label = {
            Text(stringResource(
              if (s.overlay.activeSpeakerIndices.isNotEmpty()) R.string.lt_on_air else R.string.lt_hidden))
          },
          modifier = Modifier.heightIn(min = 48.dp),
        )
      }
      if (canOperate) {
        // Layout (ltSlotCount/ltLayout/ltLongName do web -> /api/speaker layout).
        Text(stringResource(R.string.lt_slots_label), style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf(2 to R.string.lt_slots_2, 4 to R.string.lt_slots_4).forEach { (count, label) ->
            FilterChip(
              selected = (if (s.settings.speakerSlotCount == 4) 4 else 2) == count,
              onClick = { postLayout(count, s.settings.lowerThirdLayout, s.settings.lowerThirdLongName) },
              label = { Text(stringResource(label)) },
              modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            )
          }
        }
        Text(stringResource(R.string.lt_layout_label), style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf("split" to R.string.lt_layout_split, "manual" to R.string.lt_layout_manual)
            .forEach { (layout, label) ->
              FilterChip(
                selected = s.settings.lowerThirdLayout == layout,
                onClick = { postLayout(s.settings.speakerSlotCount, layout, s.settings.lowerThirdLongName) },
                label = { Text(stringResource(label), maxLines = 1) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
              )
            }
        }
        Text(stringResource(R.string.lt_long_name_label), style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf("shrink" to R.string.lt_long_name_shrink, "grow" to R.string.lt_long_name_grow)
            .forEach { (mode, label) ->
              FilterChip(
                selected = s.settings.lowerThirdLongName == mode,
                onClick = { postLayout(s.settings.speakerSlotCount, s.settings.lowerThirdLayout, mode) },
                label = { Text(stringResource(label)) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
              )
            }
        }
        if (s.settings.lowerThirdLayout == "manual") {
          Text(stringResource(R.string.lt_apply_position), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("left" to R.string.lt_position_left, "center" to R.string.lt_position_center,
              "right" to R.string.lt_position_right).forEach { (pos, label) ->
              FilterChip(
                selected = applyPosition == pos,
                onClick = { applyPosition = pos },
                label = { Text(stringResource(label), maxLines = 1) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
              )
            }
          }
          OutlinedButton(
            onClick = {
              post("/api/speaker", lowerPositionsBody(List(4) { applyPosition }),
                "Posição aplicada a todas as lower thirds")
            },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.heightIn(min = 48.dp),
          ) { Text(stringResource(R.string.lt_apply_all)) }
        }
        Text(
          stringResource(
            if (s.settings.lowerThirdTwoLayout == "grid") R.string.lt_width_grid
            else R.string.lt_width_content),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Exibição conjunta (lote 1–4).
        Text(stringResource(R.string.lt_batch_label), style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          slotIndices.forEach { index ->
            FilterChip(
              selected = index in batch,
              onClick = { batch = if (index in batch) batch - index else batch + index },
              label = { Text("LT ${index + 1}") },
              modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            )
          }
        }
        val batchBody = lowerBatchSetBody(s, batch)
        val batchOnAir = batchBody != null &&
          batchBody.optJSONArray("indices")?.length() == 0 && batch.isNotEmpty()
        Button(
          onClick = {
            if (batchBody == null) onNotice(needNameLabel)
            else post("/api/speaker", batchBody,
              if (batchOnAir) "Lower thirds removidas" else "Lower thirds no ar")
          },
          enabled = batch.isNotEmpty(),
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
          Text(stringResource(if (batchOnAir) R.string.lt_batch_hide else R.string.lt_batch_show))
        }
      }
      slotIndices.forEach { index ->
        val speaker = s.overlay.speakers.getOrNull(index)
        val active = index in s.overlay.activeSpeakerIndices
        // Prévia fiel: branco, barra teal crescendo, régua dourada, nome > descrição.
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = Color.White,
          shadowElevation = if (active) 4.dp else 0.dp,
          border = BorderStroke(1.dp, if (active) ext.tealAccent else Color(0xFFE2DED4)),
          modifier =
            Modifier.fillMaxWidth()
              .combinedClickable(
                onClick = {
                  if (canOperate) {
                    if (!active && !speakerHasContent(s, index)) {
                      onNotice(needNameLabel); editing = index
                    } else {
                      post(
                        "/api/speaker",
                        JSONObject().putAll("action" to "toggle", "index" to index),
                        if (active) "Lower third removida" else "Lower third no ar",
                      )
                    }
                  }
                },
                onLongClick = { if (canOperate) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); editing = index } },
              ),
        ) {
          Row {
            AnimatedVisibility(
              active,
              enter = expandHorizontally(tween(STANDARD, easing = Ease)),
              exit = shrinkHorizontally(tween(QUICK, easing = Ease)),
            ) {
              Box(Modifier.width(6.dp).heightIn(min = 56.dp).background(ext.tealAccent))
            }
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
              Text(
                speaker?.name.orEmpty().ifBlank { "Lower third ${index + 1}" },
                color = Color(0xFF0B3B39),
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Box(Modifier.width(56.dp).height(3.dp).background(Color(0xFFAB7800)))
              if (speaker?.showDescription == true && speaker.description.isNotBlank()) {
                Text(
                  speaker!!.description,
                  color = Color(0xFF3D3A36),
                  fontSize = 13.sp,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
            Spacer(Modifier.weight(1f))
            if (active) {
              Icon(
                Icons.Rounded.Check,
                "No ar",
                tint = ext.tealAccent,
                modifier = Modifier.padding(12.dp),
              )
            }
          }
        }
      }
      if (canOperate) {
        Text(
          "Toque exibe/oculta · apertar e segurar edita",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
  if (editing >= 0) {
    val speaker = slots.getOrNull(editing)
    var name by remember(editing) { mutableStateOf(speaker?.name.orEmpty()) }
    var desc by remember(editing) { mutableStateOf(speaker?.description.orEmpty()) }
    var showDesc by remember(editing) { mutableStateOf(speaker?.showDescription ?: true) }
    var position by remember(editing) {
      mutableStateOf(s.settings.speakerPositions.getOrNull(editing) ?: "center")
    }
    ModalBottomSheet(onDismissRequest = { editing = -1 }) {
      Column(
        Modifier.padding(16.dp).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          FloatingBackButton({ editing = -1 }, stringResource(R.string.nav_back_cd))
          Text("Editar lower third ${editing + 1}", style = MaterialTheme.typography.titleMedium)
        }
        OutlinedTextField(name, { name = it }, label = { Text("Nome") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
          desc,
          { desc = it },
          label = { Text("Descrição") },
          modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text("Mostrar descrição", Modifier.weight(1f))
          Switch(showDesc, { showDesc = it })
        }
        if (s.settings.lowerThirdLayout == "manual") {
          Text(stringResource(R.string.lt_position_label), style = MaterialTheme.typography.bodySmall)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("left" to R.string.lt_position_left, "center" to R.string.lt_position_center,
              "right" to R.string.lt_position_right).forEach { (pos, label) ->
              FilterChip(
                selected = position == pos,
                onClick = { position = pos },
                label = { Text(stringResource(label)) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
              )
            }
          }
        }
        Button(
          onClick = {
            post(
              "/api/speaker",
              JSONObject().putAll(
                "action" to "update",
                "index" to editing,
                "name" to name,
                "description" to desc,
                "showDescription" to showDesc,
              ),
              "Lower third atualizada",
            )
            if (s.settings.lowerThirdLayout == "manual" &&
              s.settings.speakerPositions.getOrNull(editing) != position) {
              val positions = (0 until 4).map {
                if (it == editing) position
                else s.settings.speakerPositions.getOrNull(it) ?: "center"
              }
              post("/api/speaker", lowerPositionsBody(positions), "Posição da lower third")
            }
            editing = -1
          },
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text("Salvar") }
      }
    }
  }
}

@Composable
private fun TimelineTab(s: RemoteState, canOperate: Boolean, post: Poster) {
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val tl = s.timeline
  var confirm by remember { mutableStateOf<RemoteTimelineSegment?>(null) }
  var resetArmed by remember { mutableStateOf(false) }
  LaunchedEffect(resetArmed) {
    if (resetArmed) { delay(4000); resetArmed = false }
  }
  // Selo de ritmo anda entre SSEs (extra monotônico desde o último state).
  val paceKey = tl.activeItemId + "|" + tl.segmentElapsedSeconds + "|" + tl.phase
  var paceExtra by remember(paceKey) { mutableIntStateOf(0) }
  LaunchedEffect(paceKey) {
    while (tl.phase == "running" || tl.phase == "media") { delay(1000); paceExtra++ }
  }
  val pacing = pacingInfo(s, paceExtra)
  val pendingAuto = pendingAutomation(s)
  LazyColumn(
    Modifier.fillMaxSize().padding(horizontal = 16.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    item { SectionTitle("Linha do tempo · ${phaseLabel(tl.phase)}") }
    if (pacing != null) {
      item {
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          val (bg, fg) = when (pacing.kind) {
            PacingKind.ON_TIME, PacingKind.EARLY -> ext.tealAccent.copy(alpha = 0.16f) to ext.tealAccent
            PacingKind.ATTENTION -> ext.ministry.copy(alpha = 0.18f) to ext.ministry
            PacingKind.CRITICAL -> ext.wineSoft to ext.wine
            else -> MaterialTheme.colorScheme.surfaceVariant to
              MaterialTheme.colorScheme.onSurfaceVariant
          }
          Surface(
            shape = RoundedCornerShape(PanelRadius.pill), color = bg,
            border = BorderStroke(1.dp, fg),
          ) {
            Text(
              pacing.text, Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
              color = fg, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            )
          }
          Spacer(Modifier.weight(1f))
          if (canOperate && tl.sessionId.isNotBlank() && tl.phase != "idle") {
            OutlinedButton(
              onClick = {
                if (!resetArmed) resetArmed = true
                else {
                  resetArmed = false
                  post("/api/action", JSONObject().put("action", "timelineReset"),
                    "Linha do tempo reiniciada")
                }
              },
              shape = RoundedCornerShape(PanelRadius.button),
              colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                containerColor = if (resetArmed) ext.wineSoft else Color.Transparent,
                contentColor = if (resetArmed) ext.wine else MaterialTheme.colorScheme.onSurface),
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Text(stringResource(
                if (resetArmed) R.string.pacing_reset_confirm else R.string.pacing_reset))
            }
          }
        }
      }
    }
    if (pendingAuto != null) {
      item {
        Surface(
          shape = RoundedCornerShape(PanelRadius.card), color = ext.wineSoft,
          border = BorderStroke(1.dp, ext.hairline), modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(pendingAuto.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (canOperate) {
              TextButton(
                onClick = {
                  post("/api/action",
                    JSONObject().putAll("action" to "cancelPendingAutomation", "kind" to pendingAuto.kind),
                    "Automação cancelada.")
                },
                modifier = Modifier.heightIn(min = 48.dp),
              ) { Text(stringResource(R.string.pending_cancel)) }
            }
          }
        }
      }
    }
    if (canOperate) {
      val step = guidedStep(s)
      item { PrimaryAction(step.label, step.sub, step.enabled) { runGuided(s, post) } }
    }
    items(tl.schedule, key = { it.id }) { seg ->
      val active = seg.id == tl.activeItemId
      val expected = seg.id == tl.expectedItemId && !active
      val done = seg.id in tl.completedItemIds
      val bg by
        animateColorAsState(
          when {
            active -> ext.tealAccent.copy(alpha = 0.20f)
            done -> MaterialTheme.colorScheme.surfaceVariant
            else -> MaterialTheme.colorScheme.surface
          },
          tween(STANDARD, easing = Ease),
          label = "seg",
        )
      Card(
        shape = RoundedCornerShape(PanelRadius.card),
        colors = CardDefaults.cardColors(containerColor = bg),
        border =
          when {
            active -> BorderStroke(2.dp, ext.tealAccent)
            expected -> BorderStroke(1.dp, ext.tealAccent.copy(alpha = 0.55f))
            else -> BorderStroke(1.dp, ext.hairline)
          },
        modifier =
          Modifier.fillMaxWidth()
            .combinedClickable(
              enabled = canOperate && !seg.disabled,
              onClick = {
                if (!canOperate || seg.disabled) return@combinedClickable
                when (seg.kind) {
                  "part" ->
                    post(
                      "/api/action",
                      JSONObject().putAll("action" to "select", "partId" to seg.partId),
                      null,
                    )
                  // Comentários/temporizador: clique simples não inicia
                  // (fase/manualOnly) — apertar e segurar confirma.
                  "opening", "closing", "timer" -> confirm = seg
                }
              },
              onLongClick = {
                if (canOperate && !seg.disabled && seg.kind in setOf("part", "opening", "closing", "timer")) {
                  haptics.performHapticFeedback(HapticFeedbackType.LongPress); confirm = seg
                }
              },
            ),
      ) {
        Row(
          Modifier.heightIn(min = 56.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            Modifier.width(5.dp).heightIn(min = 56.dp)
              .background(if (done) sectionColor(seg.sectionKey, ext).copy(alpha = 0.35f) else sectionColor(seg.sectionKey, ext))
          )
          Column(Modifier.weight(1f).padding(16.dp)) {
            Text(
              seg.title.ifBlank { seg.id },
              fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              listOfNotNull(
                  if (seg.durationKnown) fmt(seg.durationSeconds) else null,
                  if (active) "● Contando" else null,
                  if (expected) "Pré-selecionado" else null,
                  if (done) "Concluído" else null,
                  if (seg.disabled) "Desativado nas configurações" else null,
                )
                .joinToString(" · "),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // Barra proporcional à duração planejada (relativa à maior).
            val maxDur = tl.schedule.maxOfOrNull { it.durationSeconds } ?: 0
            if (seg.durationKnown && maxDur > 0) {
              Spacer(Modifier.height(6.dp))
              Box(
                Modifier.fillMaxWidth((seg.durationSeconds.toFloat() / maxDur).coerceIn(0.04f, 1f))
                  .height(4.dp)
                  .background(
                    if (done) sectionColor(seg.sectionKey, ext).copy(alpha = 0.35f)
                    else sectionColor(seg.sectionKey, ext),
                    RoundedCornerShape(PanelRadius.pill),
                  )
              )
            }
          }
          if (active) Icon(Icons.Rounded.Check, null, tint = ext.tealAccent, modifier = Modifier.padding(end = 16.dp))
        }
      }
    }
    item { Spacer(Modifier.height(16.dp)) }
  }
  confirm?.let { seg ->
    AlertDialog(
      onDismissRequest = { confirm = null },
      title = { Text("Pôr no ar?") },
      text = { Text(seg.title.ifBlank { seg.id }) },
      confirmButton = {
        TextButton(
          onClick = {
            when (seg.kind) {
              "part" -> post("/api/action", sceneBody("part", seg.partId), "Parte no ar")
              "opening" ->
                post(
                  "/api/action",
                  JSONObject().put("action", "timelineOpeningStart"),
                  "Comentários iniciais",
                )
              "closing" ->
                post(
                  "/api/action",
                  JSONObject().put("action", "timelineClosingStart"),
                  "Comentários finais",
                )
              "timer" -> post("/api/action", sceneBody("timer"), "Temporizador no ar")
              else -> post("/api/action", sceneBody("cover"), "Capa no ar")
            }
            confirm = null
          }
        ) { Text("Pôr no ar") }
      },
      dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancelar") } },
    )
  }
}

/** Poster/imagem do preview (cookie da sessão p/ /cache), sem dependência nova. */
@Composable
private fun MediaPreviewImage(host: String, item: com.example.core.RemoteMediaItem) {
  val raw = if (item.isImage) item.playUrl.ifBlank { item.poster } else item.poster
  val url =
    when {
      raw.isBlank() -> ""
      raw.startsWith("http://") || raw.startsWith("https://") -> raw
      raw.startsWith("/") -> "http://$host:${TargetResolver.SERVER_PORT}$raw"
      else -> "http://$host:${TargetResolver.SERVER_PORT}/$raw"
    }
  var bitmap by remember(url) { mutableStateOf<android.graphics.Bitmap?>(null) }
  LaunchedEffect(url) {
    if (url.isBlank()) return@LaunchedEffect
    bitmap =
      withContext(Dispatchers.IO) {
        runCatching {
          val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
          conn.connectTimeout = 4000
          conn.readTimeout = 6000
          AndroidSessionCookieStore().getCookieHeader(host)?.let { conn.setRequestProperty("Cookie", it) }
          conn.inputStream.use { android.graphics.BitmapFactory.decodeStream(it) }
        }.getOrNull()
      }
  }
  val bmp = bitmap
  if (bmp != null) {
    Image(bmp.asImageBitmap(), item.title, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
  } else {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      Icon(
        if (item.isImage) Icons.Rounded.Image else Icons.Rounded.PlayArrow,
        item.title,
        tint = Color.White.copy(alpha = 0.85f),
        modifier = Modifier.size(48.dp),
      )
    }
  }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun MediaTab(
  s: RemoteState,
  canOperate: Boolean,
  host: String,
  isTablet: Boolean = false,
  preview: Boolean = false,
  post: Poster,
  operatePost: OperatePoster,
  onNotice: (String) -> Unit,
  onOpenSong: () -> Unit,
) {
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  var selectedKey by remember { mutableStateOf<String?>(null) }
  var details by remember { mutableStateOf<RemoteMediaItem?>(null) }
  var editorTarget by remember { mutableStateOf<RemoteMediaItem?>(null) }
  var showEditor by remember { mutableStateOf(false) }
  var showOverview by remember { mutableStateOf(false) }
  var deleteTarget by remember { mutableStateOf<RemoteMediaItem?>(null) }
  var deleting by remember { mutableStateOf(false) }
  val scope = rememberCoroutineScope()
  var query by remember { mutableStateOf("") }
  val allItems = remember(s) { s.mergedMediaItems() }
  val items = remember(allItems, query) {
    if (query.isBlank()) allItems
    else allItems.filter { (it.title + " " + it.name + " " + it.partTitle).contains(query, true) }
  }
  val songs = s.meeting?.songs.orEmpty() + s.meeting?.watchtowerSongs.orEmpty()
  val video = s.overlay.video
  val anyOnAir = mediaOnAir(s)
  val selected =
    items.firstOrNull { it.key == selectedKey }
      ?: items.firstOrNull {
        anyOnAir && (video.sourceId == it.sourceId || video.sourceId == it.id)
      }
      ?: items.firstOrNull()
  val mediaGrid: @Composable (Modifier) -> Unit = { mod ->
      LazyVerticalGrid(
        columns = GridCells.Adaptive(if (isTablet) 180.dp else 150.dp),
        modifier = mod,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(items, key = { it.key }) { item ->
          val onAir =
            anyOnAir && (video.sourceId == item.sourceId || video.sourceId == item.id)
          Card(
            shape = RoundedCornerShape(PanelRadius.card),
            colors = CardDefaults.cardColors(containerColor = if (selectedKey == item.key && !onAir) ext.ministry.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surface), border = when { onAir -> BorderStroke(2.dp, ext.tealAccent); selectedKey == item.key -> BorderStroke(2.dp, ext.ministry); else -> BorderStroke(1.dp, ext.hairline) },
            modifier =
              Modifier.combinedClickable(
                onClick = { selectedKey = item.key },
                onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); details = item },
              ),
          ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Box(
                Modifier.fillMaxWidth().height(72.dp)
                  .background(Color.Black, RoundedCornerShape(PanelRadius.floating))
              ) { MediaPreviewImage(host, item) }
              Text(
                item.title.ifBlank { item.name },
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(shape = RoundedCornerShape(50), color = ext.tealAccent.copy(alpha = 0.16f)) {
                  Text(
                    when {
                      onAir -> "No ar"
                      item.available -> "Local"
                      else -> "Online"
                    },
                    Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                  )
                }
                if (item.durationSeconds > 0) {
                  Text(fmt(item.durationSeconds), fontSize = 11.sp)
                }
              }
            }
          }
        }
      }
  }
  val mediaDetail: @Composable () -> Unit = {
      if (anyOnAir) {
        Card(shape = RoundedCornerShape(PanelRadius.card), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, LocalMeetingPanelColors.current.hairline), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
          Column(Modifier.padding(12.dp)) {
            Text(video.title.ifBlank { "Mídia no ar" }, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(
              "${fmt(video.currentTimeSeconds.toInt())} / ${fmt(video.durationSeconds.toInt())}",
              style = MaterialTheme.typography.bodySmall,
            )
            if (video.durationSeconds > 0) {
              var seekPos by remember(video.sessionId) { mutableStateOf<Float?>(null) }
              Text("Posição", style = MaterialTheme.typography.labelMedium)
              Slider(
                value = seekPos ?: (video.currentTimeSeconds / video.durationSeconds).toFloat().coerceIn(0f, 1f),
                onValueChange = { seekPos = it },
                onValueChangeFinished = {
                  if (canOperate) seekPos?.let { frac ->
                    post("/api/video", JSONObject().putAll("action" to "seek",
                      "position" to frac * video.durationSeconds,
                      "sessionId" to video.sessionId), null)
                  }
                  seekPos = null
                },
                enabled = canOperate,
              )
              var vol by remember(video.sessionId) { mutableStateOf<Float?>(null) }
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.VolumeUp, "Volume")
                Slider(
                  value = vol ?: video.volume.toFloat().coerceIn(0f, 100f),
                  onValueChange = { vol = it },
                  onValueChangeFinished = {
                    if (canOperate) vol?.let { v ->
                      post("/api/video", JSONObject().putAll("action" to "volume",
                        "volume" to v.toInt(), "sessionId" to video.sessionId), null)
                    }
                    vol = null
                  },
                  valueRange = 0f..100f, enabled = canOperate,
                  modifier = Modifier.weight(1f),
                )
                Text("${(vol ?: video.volume.toFloat()).toInt()}%")
              }
            }
            if (canOperate) {
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                  onClick = {
                    post(
                      "/api/video",
                      JSONObject().putAll(
                        "action" to "seek",
                        "position" to (video.currentTimeSeconds - 10).coerceAtLeast(0.0),
                        "sessionId" to video.sessionId,
                      ),
                      null,
                    )
                  },
                  shape = RoundedCornerShape(PanelRadius.button),
                  modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("−10s") }
                Button(
                  onClick = {
                    post(
                      "/api/video",
                      JSONObject().putAll(
                        "action" to if (video.playing) "pause" else "resume",
                        "sessionId" to video.sessionId,
                      ),
                      null,
                    )
                  },
                  shape = RoundedCornerShape(PanelRadius.button),
                  modifier = Modifier.heightIn(min = 48.dp),
                ) {
                  Icon(if (video.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null)
                }
                OutlinedButton(
                  onClick = {
                    post(
                      "/api/video",
                      JSONObject().putAll(
                        "action" to "seek",
                        "position" to video.currentTimeSeconds + 15,
                        "sessionId" to video.sessionId,
                      ),
                      null,
                    )
                  },
                  shape = RoundedCornerShape(PanelRadius.button),
                  modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("+15s") }
                OutlinedButton(
                  onClick = {
                    post(
                      "/api/video",
                      JSONObject().putAll("action" to "stop", "sessionId" to video.sessionId),
                      "Mídia ocultada",
                    )
                  },
                  shape = RoundedCornerShape(PanelRadius.button),
                  modifier = Modifier.heightIn(min = 48.dp),
                ) { Icon(Icons.Rounded.Stop, "Parar") }
              }
            }
          }
        }
      }
      // Preview fiel ao remote: visual 16:9, título, meta; toque duplo exibe/atualiza.
      selected?.let { sel ->
        val selOnAir =
          anyOnAir && (video.sourceId == sel.sourceId || video.sourceId == sel.id)
        Card(
          shape = RoundedCornerShape(PanelRadius.card),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, ext.hairline),
          modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).animateContentSize(tween(STANDARD, easing = Ease))
            .combinedClickable(
              onClick = {},
              onDoubleClick = {
                if (canOperate && !selOnAir) {
                  post("/api/video", JSONObject().putAll("action" to "play", "id" to sel.id,
                    "sourceId" to sel.sourceId.ifBlank { sel.id }, "url" to sel.playUrl,
                    "title" to sel.title.ifBlank { sel.name }, "poster" to sel.poster,
                    "duration" to sel.durationSeconds, "type" to sel.type, "sectionKey" to "media"), sel.title)
                }
              },
            ),
        ) {
          Column {
            Box(Modifier.fillMaxWidth().height(if (isTablet) 220.dp else 150.dp).background(Color.Black)) {
              Crossfade(sel.key, animationSpec = tween(STANDARD, easing = Ease), label = "preview") { _ ->
                MediaPreviewImage(host, sel)
              }
              if (selOnAir) {
                Surface(shape = RoundedCornerShape(50), color = ext.tealAccent,
                  modifier = Modifier.align(Alignment.TopStart).padding(10.dp)) {
                  Text("No ar", Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
              }
            }
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(sel.title.ifBlank { sel.name }, fontWeight = FontWeight.Bold, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
              Text(
                listOfNotNull(
                  if (sel.isImage) "Imagem" else "Vídeo",
                  sel.partTitle.ifBlank { null },
                  if (sel.durationSeconds > 0) fmt(sel.durationSeconds) else null,
                  if (sel.available) "Local" else "Online",
                  if (selOnAir) "no ar" else null,
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
      if (canOperate && selected != null) {
        val onAir =
          anyOnAir && (video.sourceId == selected.sourceId || video.sourceId == selected.id)
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          val selIdx = items.indexOf(selected)
          OutlinedButton(
            onClick = { items.getOrNull(selIdx - 1)?.let { selectedKey = it.key } },
            enabled = selIdx > 0, shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.heightIn(min = 48.dp),
          ) { Icon(Icons.Rounded.SkipPrevious, "Mídia anterior") }
          OutlinedButton(
            onClick = { items.getOrNull(selIdx + 1)?.let { selectedKey = it.key } },
            enabled = selIdx in 0 until items.lastIndex, shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.heightIn(min = 48.dp),
          ) { Icon(Icons.Rounded.SkipNext, "Próxima mídia") }
          Button(
            onClick = {
              if (onAir) {
                post("/api/video", JSONObject().put("action", "stop"), "Mídia ocultada")
              } else {
                post(
                  "/api/video",
                  JSONObject().putAll(
                    "action" to "play",
                    "id" to selected.id,
                    "sourceId" to selected.sourceId.ifBlank { selected.id },
                    "url" to selected.playUrl, "title" to selected.title.ifBlank { selected.name },
                    "poster" to selected.poster, "duration" to selected.durationSeconds,
                    "type" to selected.type, "sectionKey" to "media",
                  ),
                  selected.title,
                )
              }
            },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
          ) { Text(if (onAir) "Ocultar" else if (anyOnAir) "Atualizar" else "Exibir", maxLines = 1) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = {
              post(
                "/api/video",
                JSONObject().putAll(
                  "action" to "setTitle",
                  "visible" to !(onAir && video.showTitle), "sessionId" to video.sessionId,
                ),
                null,
              )
            },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
          ) { Text(if (onAir && video.showTitle) "Título visível" else "Exibir título") }
          OutlinedButton(
            onClick = { details = selected },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.heightIn(min = 48.dp),
          ) { Text("Detalhes") }
        }
        }
      }
  }
  Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
    OutlinedTextField(
      value = query, onValueChange = { query = it },
      label = { Text("Buscar mídia") }, singleLine = true,
      leadingIcon = { Icon(Icons.Rounded.Search, null) },
      modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
    if (query.isNotBlank() && items.isEmpty()) {
      Text("Nenhuma mídia encontrada.", Modifier.padding(vertical = 8.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (meetingIsWeekend(s)) {
      Spacer(Modifier.height(8.dp))
      OpeningSongRow(s, onOpenSong)
    }
    SectionTitle("Cânticos")
    LazyColumn(
      Modifier.heightIn(max = if (isTablet) 220.dp else 150.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      items(songs, key = { it.id + it.occurrence }) { song ->
        Card(shape = RoundedCornerShape(PanelRadius.card), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, LocalMeetingPanelColors.current.hairline), modifier = Modifier.fillMaxWidth()) {
          Row(
            Modifier.padding(12.dp).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Rounded.MusicNote, null, tint = ext.tealAccent)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
              Text(
                songLabel(song.number, song.title),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
              if (song.durationSeconds > 0) {
                Text(fmt(song.durationSeconds), style = MaterialTheme.typography.bodySmall)
              }
            }
            if (canOperate) {
              Button(
                onClick = {
                  post(
                    "/api/video",
                    JSONObject().putAll(
                      "action" to "play",
                      "id" to song.id,
                      "sourceId" to song.sourceId.ifBlank { song.id },
                      "url" to song.url.ifBlank { song.videoUrl }, "title" to song.title,
                      "poster" to song.poster, "duration" to song.durationSeconds, "sectionKey" to "song",
                    ),
                    song.title,
                  )
                },
                shape = RoundedCornerShape(PanelRadius.button),
                modifier = Modifier.heightIn(min = 48.dp),
              ) { Text("Tocar") }
            }
          }
        }
      }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.weight(1f)) { SectionTitle("Mostrar mídias") }
      Text(
        "${items.size} itens",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    // Ferramentas do /remote: adicionar/editar/excluir (operar) + visão geral.
    Row(
      Modifier.fillMaxWidth().padding(bottom = 8.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      if (canOperate) {
        OutlinedButton(
          onClick = { editorTarget = null; showEditor = true },
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.weight(1f).heightIn(min = 48.dp),
          contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
        ) { Text("Adicionar", fontSize = 13.sp, maxLines = 1) }
        OutlinedButton(
          onClick = { editorTarget = selected; showEditor = true },
          enabled = selected != null,
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.weight(1f).heightIn(min = 48.dp),
          contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
        ) { Text("Editar", fontSize = 13.sp, maxLines = 1) }
        OutlinedButton(
          onClick = { deleteTarget = selected },
          enabled = mediaCanDelete(selected),
          shape = RoundedCornerShape(PanelRadius.button),
          colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
            contentColor = ext.wine),
          modifier = Modifier.weight(1f).heightIn(min = 48.dp),
          contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
        ) { Text("Excluir", fontSize = 13.sp, maxLines = 1) }
      }
      OutlinedButton(
        onClick = { showOverview = true },
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.weight(1.2f).heightIn(min = 48.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
      ) { Text("Visão geral", fontSize = 13.sp, maxLines = 1) }
    }
    if (canOperate && selected?.official == true) {
      Text(
        "Mídia oficial não se exclui — editar cria a sua cópia.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
      )
    }
    if (isTablet) {
      // Tablet master-detail: grade à esquerda, preview/ações fixos à direita.
      Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        mediaGrid(Modifier.weight(1f).fillMaxSize())
        Column(Modifier.width(400.dp).fillMaxSize()
          .verticalScroll(rememberScrollState())) {
          mediaDetail()
        }
      }
    } else {
      mediaGrid(Modifier.weight(1f))
      mediaDetail()
    }
  }
  details?.let { item ->
    ModalBottomSheet(onDismissRequest = { details = null }) {
      Column(
        Modifier.padding(16.dp).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          if (item.isImage) "IMAGEM" else "MÍDIA",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.Bold,
        )
        Box(
          Modifier.fillMaxWidth().height(180.dp)
            .background(Color.Black, RoundedCornerShape(PanelRadius.card))
        ) { MediaPreviewImage(host, item) }
        Text(item.title.ifBlank { item.name }, style = MaterialTheme.typography.titleLarge)
        if (item.partTitle.isNotBlank()) Text(item.partTitle)
        Text(if (item.available) "Cópia local pronta" else "Só online — sem cópia local")
        if (item.durationSeconds > 0) Text("Duração ${fmt(item.durationSeconds)}")
        if (canOperate) {
          Button(
            onClick = {
              post(
                "/api/video",
                JSONObject().putAll(
                  "action" to "play",
                  "id" to item.id,
                  "sourceId" to item.sourceId.ifBlank { item.id },
                  "url" to item.playUrl, "title" to item.title.ifBlank { item.name },
                  "poster" to item.poster, "duration" to item.durationSeconds,
                  "type" to item.type, "sectionKey" to "media",
                ),
                item.title,
              )
              details = null
            },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
          ) { Text(if (anyOnAir) "Atualizar no OBS" else "Exibir no OBS") }
          OutlinedButton(
            onClick = {
              post(
                "/api/video",
                JSONObject().putAll(
                  "action" to "setTitle",
                  "visible" to true, "sessionId" to video.sessionId,
                ),
                null,
              )
              details = null
            },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
          ) { Text("Exibir título") }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
              onClick = { editorTarget = item; details = null; showEditor = true },
              shape = RoundedCornerShape(PanelRadius.button),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) { Text("Editar") }
            OutlinedButton(
              onClick = { deleteTarget = item; details = null },
              enabled = mediaCanDelete(item),
              shape = RoundedCornerShape(PanelRadius.button),
              colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                contentColor = ext.wine),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) { Text("Excluir") }
          }
        }
      }
    }
  }
  if (showEditor && canOperate) {
    MediaEditorSheet(
      edited = editorTarget,
      post = operatePost,
      onSaved = { edited, url ->
        onNotice("Mídia salva.")
        // Seleção segue a cópia salva quando o state novo chegar.
        findSavedMedia(allItems, edited, url)?.let { selectedKey = it.key }
          ?: run { selectedKey = edited?.sourceId?.ifBlank { null } ?: selectedKey }
      },
      onDismiss = { showEditor = false },
    )
  }
  if (showOverview) {
    MediaOverviewSheet(
      items = allItems,
      selectedKey = selected?.key,
      canOperate = canOperate,
      anyOnAir = anyOnAir,
      isOnAir = { item -> anyOnAir && (video.sourceId == item.sourceId || video.sourceId == item.id) },
      onSelect = { selectedKey = it.key },
      onShow = { item ->
        selectedKey = item.key
        if (anyOnAir && (video.sourceId == item.sourceId || video.sourceId == item.id)) {
          post("/api/video", JSONObject().put("action", "stop"), "Mídia ocultada")
        } else {
          post(
            "/api/video",
            JSONObject().putAll(
              "action" to "play", "id" to item.id,
              "sourceId" to item.sourceId.ifBlank { item.id },
              "url" to item.playUrl, "title" to item.title.ifBlank { item.name },
              "poster" to item.poster, "duration" to item.durationSeconds,
              "type" to item.type, "sectionKey" to "media",
            ),
            item.title,
          )
        }
        showOverview = false
      },
      onDetails = { details = it; showOverview = false },
      onDismiss = { showOverview = false },
    )
  }
  deleteTarget?.let { item ->
    AlertDialog(
      onDismissRequest = { if (!deleting) deleteTarget = null },
      title = { Text("Excluir mídia?") },
      text = {
        Text(
          "Excluir \u201c" + item.title.ifBlank { item.name } + "\u201d da biblioteca?" +
            if (item.sourceId.isNotBlank())
              " Se for a sua cópia de uma mídia oficial, o original volta."
            else "")
      },
      confirmButton = {
        TextButton(
          enabled = !deleting,
          onClick = {
            deleting = true
            scope.launch {
              operatePost("/api/media", mediaDeleteBody(item), 30_000)
                .onSuccess {
                  deleting = false; deleteTarget = null; selectedKey = null
                  onNotice("Mídia excluída.")
                }
                .onFailure {
                  deleting = false
                  onNotice(it.message ?: "Não foi possível excluir.")
                }
            }
          },
        ) { Text(if (deleting) "Excluindo…" else "Excluir", color = ext.wine) }
      },
      dismissButton = {
        TextButton(enabled = !deleting, onClick = { deleteTarget = null }) {
          Text("Cancelar")
        }
      },
    )
  }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun PartsTab(s: RemoteState, canOperate: Boolean, post: Poster) {
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  var details by remember { mutableStateOf<RemotePart?>(null) }
  var query by remember { mutableStateOf("") }
  val programAll = s.meeting?.program.orEmpty()
  val program = remember(programAll, query) {
    if (query.isBlank()) programAll
    else programAll.filter { (it.title + " " + it.section + " " + it.number).contains(query, true) }
  }
  val selected =
    programAll.firstOrNull { it.id == s.overlay.selectedPartId }
      ?: programAll.firstOrNull { it.id == s.overlay.activePartId }
      ?: programAll.firstOrNull()
  val partOnAir = s.overlay.visible && s.overlay.mode == "part"
  Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
    OutlinedTextField(
      value = query, onValueChange = { query = it },
      label = { Text("Buscar parte") }, singleLine = true,
      leadingIcon = { Icon(Icons.Rounded.Search, null) },
      modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    )
    if (query.isNotBlank() && program.isEmpty()) {
      Text("Nenhuma parte encontrada.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      program.groupBy { it.section.ifBlank { "Programa" } }.forEach { (section, parts) ->
        item { SectionTitle(section) }
        items(parts, key = { it.id }) { part ->
          val isSelected = part.id == s.overlay.selectedPartId
          val isActive = partOnAir && part.id == s.overlay.activePartId
          Card(
            shape = RoundedCornerShape(PanelRadius.card),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border =
              when {
                isActive -> BorderStroke(2.dp, ext.tealAccent)
                isSelected -> BorderStroke(2.dp, ext.ministry)
                else -> BorderStroke(1.dp, ext.hairline)
              },
            modifier =
              Modifier.fillMaxWidth()
                .combinedClickable(
                  onClick = {
                    if (canOperate) {
                      post(
                        "/api/action",
                        JSONObject().putAll("action" to "select", "partId" to part.id),
                        null,
                      )
                    }
                  },
                  onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); details = part },
                ),
          ) {
            Row(
              Modifier.padding(16.dp).heightIn(min = 48.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                if (part.number > 0) "${part.number}" else "·",
                fontWeight = FontWeight.Bold,
                color = sectionColor(part.sectionKey, ext),
                modifier = Modifier.width(32.dp),
              )
              Column(Modifier.weight(1f)) {
                Text(part.title, fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal)
                Text(
                  listOfNotNull(
                      part.durationLabel.ifBlank { null },
                      if (isActive) "● No ar" else null,
                      if (isSelected && !isActive) "Selecionada" else null,
                    )
                    .joinToString(" · "),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              TextButton(onClick = { details = part }) { Text("Detalhes") }
            }
          }
        }
      }
      item { Spacer(Modifier.height(8.dp)) }
    }
    if (canOperate && selected != null) {
      Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        val idx = programAll.indexOf(selected)
        OutlinedButton(
          onClick = {
            programAll.getOrNull(idx - 1)?.let {
              post("/api/action", JSONObject().putAll("action" to "select", "partId" to it.id), null)
            }
          },
          enabled = idx > 0,
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.heightIn(min = 48.dp),
        ) { Text("Anterior") }
        Button(
          onClick = {
            if (partOnAir && s.overlay.activePartId == selected.id) {
              post("/api/action", sceneBody("hide"), "Ocultado")
            } else {
              post("/api/action", sceneBody("part", selected.id), "Parte no ar: ${selected.title}")
            }
          },
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.weight(1f).heightIn(min = 48.dp),
        ) {
          Text(
            when {
              partOnAir && s.overlay.activePartId == selected.id -> "Ocultar parte"
              partOnAir -> "Atualizar parte"
              else -> "Exibir parte"
            }
          )
        }
        OutlinedButton(
          onClick = {
            programAll.getOrNull(idx + 1)?.let {
              post("/api/action", JSONObject().putAll("action" to "select", "partId" to it.id), null)
            }
          },
          enabled = idx in 0 until programAll.lastIndex,
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.heightIn(min = 48.dp),
        ) { Text("Próxima") }
      }
    }
  }
  details?.let { part ->
    ModalBottomSheet(onDismissRequest = { details = null }) {
      Column(
        Modifier.padding(16.dp).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(part.section.uppercase(), style = MaterialTheme.typography.labelMedium)
        Text(part.title, style = MaterialTheme.typography.titleLarge)
        if (part.durationLabel.isNotBlank()) Text("Duração ${part.durationLabel}")
        if (part.detail.isNotBlank()) Text(part.detail)
        if (canOperate) {
          Button(
            onClick = {
              post("/api/action", sceneBody("part", part.id), "Parte no ar: ${part.title}")
              details = null
            },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
          ) { Text(if (partOnAir) "Atualizar parte" else "Exibir parte") }
          OutlinedButton(
            onClick = {
              post("/api/action", JSONObject().putAll("action" to "select", "partId" to part.id), null)
              details = null
            },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
          ) { Text("Só selecionar") }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun MoreTab(
  s: RemoteState,
  session: RemoteSession?,
  host: String,
  liveNotifEnabled: Boolean,
  onToggleLiveNotif: (Boolean) -> Unit,
  onChangePc: () -> Unit,
  onScanNewQr: () -> Unit,
  post: Poster,
  onOpenWeek: () -> Unit,
  onOpenSong: () -> Unit,
) {
  LazyColumn(
    Modifier.fillMaxSize().padding(horizontal = 16.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    item { SectionTitle("Reunião") }
    item {
      OutlinedButton(
        onClick = onOpenWeek,
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
      ) { Text("Escolher semana / data") }
    }
    if (meetingIsWeekend(s)) {
      item { OpeningSongRow(s, onOpenSong) }
    }
    item { SectionTitle("Nesta sessão") }
    item {
      Card(shape = RoundedCornerShape(PanelRadius.card), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, LocalMeetingPanelColors.current.hairline), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("PC: $host")
          Text("Reunião: ${s.meeting?.label.orEmpty()}")
          Text(
            "Papel: " +
              when {
                session?.canOperate == true -> "Operação"
                session != null -> "Somente leitura"
                else -> "—"
              }
          )
          Text("Perfil: ${s.activeProfile?.name.orEmpty()}")
        }
      }
    }
    item {
      Card(shape = RoundedCornerShape(PanelRadius.card), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, LocalMeetingPanelColors.current.hairline), modifier = Modifier.fillMaxWidth()) {
        Row(
          Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(Modifier.weight(1f)) {
            Text("Timer na notificação", fontWeight = FontWeight.SemiBold)
            Text(
              "Cronômetro ao vivo fora do app, só durante a sessão.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(checked = liveNotifEnabled, onCheckedChange = onToggleLiveNotif)
        }
      }
    }
    item { SectionTitle("Congregação") }
    item {
      var confirmSwitch by remember { mutableStateOf<com.example.core.RemoteProfile?>(null) }
      Card(shape = RoundedCornerShape(PanelRadius.card), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, LocalMeetingPanelColors.current.hairline), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 4.dp)) {
          if (s.profiles.isEmpty()) {
            Text("Nenhuma congregação carregada.", Modifier.padding(16.dp))
          }
          s.profiles.forEach { profile ->
            val active = profile.id == s.activeProfileId
            Row(
              Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .combinedClickable(enabled = session?.canOperate == true && !active) {
                  if (s.overlay.visible || mediaOnAir(s)) confirmSwitch = profile
                  else post("/api/profiles/switch", JSONObject().put("id", profile.id),
                    "Congregação: ${profile.congregationName.ifBlank { profile.name }}")
                }
                .padding(horizontal = 16.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Box(Modifier.size(14.dp).clip(RoundedCornerShape(50))
                .background(runCatching { Color(android.graphics.Color.parseColor(profile.color)) }
                  .getOrDefault(LocalMeetingPanelColors.current.tealAccent)))
              Spacer(Modifier.width(12.dp))
              Column(Modifier.weight(1f)) {
                Text(profile.congregationName.ifBlank { profile.name },
                  fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                if (profile.name.isNotBlank() && profile.name != profile.congregationName) {
                  Text(profile.name, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
              }
              if (active) {
                Icon(Icons.Rounded.Check, "Ativa", tint = LocalMeetingPanelColors.current.tealAccent)
                Text(" Ativa", fontWeight = FontWeight.Bold,
                  color = LocalMeetingPanelColors.current.tealAccent)
              } else if (session?.canOperate == true) {
                Text("Trocar", color = LocalMeetingPanelColors.current.tealAccent,
                  fontWeight = FontWeight.SemiBold)
              }
            }
          }
          if (session != null && session?.canOperate != true) {
            Text("Somente leitura: trocar de congregação pede o papel de operação.",
              Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
      }
      confirmSwitch?.let { profile ->
        AlertDialog(
          onDismissRequest = { confirmSwitch = null },
          title = { Text("Trocar de congregação?") },
          text = { Text("Há algo no ar. Trocar para ${profile.congregationName.ifBlank { profile.name }} mesmo assim?") },
          confirmButton = {
            TextButton(onClick = {
              post("/api/profiles/switch",
                JSONObject().putAll("id" to profile.id, "confirmLive" to true),
                "Congregação: ${profile.congregationName.ifBlank { profile.name }}")
              confirmSwitch = null
            }) { Text("Trocar") }
          },
          dismissButton = { TextButton(onClick = { confirmSwitch = null }) { Text("Cancelar") } },
        )
      }
    }

    item { SectionTitle("Antes de começar") }
    item {
      var open by remember { mutableStateOf(false) }
      var report by remember { mutableStateOf<JSONObject?>(null) }
      var loading by remember { mutableStateOf(false) }
      var failed by remember { mutableStateOf(false) }
      val scope = rememberCoroutineScope()
      fun load() {
        loading = true; failed = false
        scope.launch {
          RemoteApi().fetchJson(host, "/api/preflight")
            .onSuccess { report = it }
            .onFailure { failed = true }
          loading = false
        }
      }
      OutlinedButton(
        onClick = { open = true; load() },
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
      ) { Text("Checklist pré-reunião") }
      if (open) {
        ModalBottomSheet(onDismissRequest = { open = false }) {
          Column(
            Modifier.padding(16.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text("ANTES DE COMEÇAR", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Text("Checklist pré-reunião", style = MaterialTheme.typography.titleLarge)
            when {
              loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("Verificando…")
              }
              failed -> Text("Não foi possível verificar agora.")
              report != null -> {
                val entries = mutableListOf<Pair<String, JSONObject>>()
                listOf("checks" to "", "items" to "Prontidão por item").forEach { (key, heading) ->
                  val arr = report?.optJSONArray(key)
                  if (arr != null) for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { entries += heading to it }
                  }
                }
                val pending = entries.count { it.second.optString("status") in setOf("warning", "error") }
                Text(if (pending == 0) "Tudo pronto nos itens verificáveis."
                  else "$pending ${if (pending == 1) "item" else "itens"} para verificar antes de começar.")
                if (entries.isEmpty()) Text("Nenhuma verificação disponível agora.")
                var lastHeading = ""
                entries.forEach { (heading, entry) ->
                  if (heading.isNotBlank() && heading != lastHeading) {
                    lastHeading = heading; SectionTitle(heading)
                  }
                  val status = entry.optString("status", "unknown")
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(50)).background(
                      when (status) {
                        "ok" -> LocalMeetingPanelColors.current.tealAccent
                        "warning" -> LocalMeetingPanelColors.current.ministry
                        "error" -> LocalMeetingPanelColors.current.wine
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                      }))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                      Text(entry.optString("label").ifBlank { entry.optString("title", "Verificação") },
                        fontWeight = FontWeight.SemiBold)
                      val detail = entry.optString("detail")
                      if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(when (status) {
                      "ok" -> "Pronto"; "warning" -> "Atenção"; "error" -> "Corrigir"
                      else -> "Não verificável"
                    }, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                  }
                }
              }
            }
            Button(onClick = { load() }, enabled = !loading,
              shape = RoundedCornerShape(PanelRadius.button),
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Verificar de novo") }
          }
        }
      }
    }
    item { LowerCard(s, session?.canOperate == true, post) }
    item {
      OutlinedButton(
        onClick = onScanNewQr,
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
      ) {
        Icon(Icons.Rounded.QrCodeScanner, null)
        Spacer(Modifier.width(8.dp))
        Text("Ler QR de outro PC")
      }
    }
    item {
      OutlinedButton(
        onClick = onChangePc,
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
      ) { Text("Trocar de PC") }
      Spacer(Modifier.height(16.dp))
    }
  }
}
