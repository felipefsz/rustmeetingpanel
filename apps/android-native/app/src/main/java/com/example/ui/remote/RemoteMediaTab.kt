package com.example.ui.remote

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.MediaTitleToggleAction
import com.example.core.MediaTypeFilter
import com.example.core.RemoteMediaItem
import com.example.core.RemoteState
import com.example.core.filterMediaByType
import com.example.core.findSavedMedia
import com.example.core.mediaCanDelete
import com.example.core.mediaDeleteBody
import com.example.core.mediaItemMatchesOnAir
import com.example.core.mediaTitleToggleAction
import com.example.core.mediaTitleVisibleOnAir
import com.example.core.displaySongs
import com.example.core.meetingIsWeekend
import com.example.network.AndroidSessionCookieStore
import com.example.network.TargetResolver
import com.example.ui.LocalizedSheetContent
import com.example.ui.SheetHeaderRow
import com.example.ui.MediaEditorSheet
import com.example.ui.MediaOverviewSheet
import com.example.ui.MediaSceneButton
import com.example.ui.MediaStatePill
import com.example.ui.OpeningSongRow
import com.example.ui.OperatePoster
import com.example.ui.shell.glassAlpha
import com.example.ui.shell.PanelSegmentedControl
import com.example.ui.shell.glassBorder
import com.example.ui.str
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.MediaStageBg
import com.example.ui.theme.PanelControl
import com.example.ui.theme.PanelRadius
import com.example.ui.theme.bestOnColor
import com.example.ui.theme.ensureContrast
import com.example.ui.userMessage
import com.example.ui.sheetCap
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

private sealed interface LiveMediaConfirm {
  data class Hide(val currentTitle: String) : LiveMediaConfirm
  data class Swap(val currentTitle: String, val item: RemoteMediaItem) : LiveMediaConfirm
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun MediaTab(
  s: RemoteState,
  clock: LiveClock = LiveClock(),
  canOperate: Boolean,
  host: String,
  isTablet: Boolean = false,
  isLandscape: Boolean = false,
  bottomPadding: Dp = 16.dp,
  topPadding: Dp = 8.dp,
  canUndo: Boolean = false,
  onUndo: () -> Unit = {},
  reduceTransparency: Boolean = false,
  post: Poster,
  operatePost: OperatePoster,
  onNotice: (String) -> Unit,
  onOpenSong: () -> Unit,
  // Destaque local vindo da busca (bloco 39): seleciona SÓ neste
  // aparelho (selectedKey já é local) e rola até o item/cântico,
  // sem pôr nada no ar nem selecionar no PC.
  focusMediaKey: String = "",
  focusSongNumber: Int = -1,
  focusSongOccurrence: Int = 0,
  focusNonce: Int = 0,
  // Pull-to-refresh (bloco 42): estado/busca do pai; aqui só o gesto.
  isRefreshing: Boolean = false,
  onPullRefresh: () -> Unit = {},
  pullRefreshEnabled: Boolean = false,
  pullRefreshStatus: String = "",
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  var selectedKey by remember { mutableStateOf<String?>(null) }
  var details by remember { mutableStateOf<RemoteMediaItem?>(null) }
  var editorTarget by remember { mutableStateOf<RemoteMediaItem?>(null) }
  var showEditor by remember { mutableStateOf(false) }
  var showOverview by remember { mutableStateOf(false) }
  var fullscreenPreview by remember { mutableStateOf(false) }
  var fullscreenItem by remember { mutableStateOf<RemoteMediaItem?>(null) }
  var deleteTarget by remember { mutableStateOf<RemoteMediaItem?>(null) }
  var deleting by remember { mutableStateOf(false) }
  var liveConfirm by remember { mutableStateOf<LiveMediaConfirm?>(null) }
  val scope = rememberCoroutineScope()
  var query by remember { mutableStateOf("") }
  var typeFilter by remember { mutableStateOf(MediaTypeFilter.ALL) }
  val allItems = remember(s) { s.mergedMediaItems() }
  val itemsByType = remember(allItems, typeFilter) { filterMediaByType(allItems, typeFilter) }
  val items = remember(itemsByType, query) {
    if (query.isBlank()) itemsByType
    else itemsByType.filter { (it.title + " " + it.name + " " + it.partTitle).contains(query, true) }
  }
  val songs = displaySongs(s)
  val video = s.overlay.video
  val anyOnAir = mediaOnAir(s)
  // Imagem no ar não tem pausa/posição/volume (só vídeo): transporte
  // some, fica só tirar do ar.
  val imageOnAir = anyOnAir && (s.overlay.mode == "image" || video.mediaType == "image")
  val selected =
    items.firstOrNull { it.key == selectedKey }
      ?: items.firstOrNull {
        anyOnAir && mediaItemMatchesOnAir(video.sourceId, it)
      }
      ?: items.firstOrNull()
  val mediaListState = rememberLazyListState()
  val mediaGridState = rememberLazyGridState()
  val songsListState = rememberLazyListState()
  var scrolledFocusNonce by remember { mutableStateOf(0) }
  LaunchedEffect(focusNonce, items, songs, isTablet) {
    if (focusNonce == 0 || scrolledFocusNonce == focusNonce) return@LaunchedEffect
    if (query.isNotBlank() || typeFilter != MediaTypeFilter.ALL) {
      query = ""
      typeFilter = MediaTypeFilter.ALL
      return@LaunchedEffect // items recompõe sem filtro e o efeito volta
    }
    when {
      focusMediaKey.isNotBlank() -> {
        val idx = items.indexOfFirst { it.key == focusMediaKey }
        if (idx < 0) return@LaunchedEffect
        selectedKey = focusMediaKey
        scrolledFocusNonce = focusNonce
        runCatching {
          if (isTablet) {
            mediaGridState.animateScrollToItem(idx)
          } else {
            // busca + título cânticos + cânticos + ações + detalhe
            val detailRows = if (selected != null || anyOnAir) 1 else 0
            mediaListState.animateScrollToItem(3 + songs.size + detailRows + idx / 2)
          }
        }
      }
      focusSongNumber >= 0 -> {
        val idx =
          songs.indexOfFirst {
            it.number == focusSongNumber && it.occurrence == focusSongOccurrence
          }.takeIf { it >= 0 }
            ?: songs.indexOfFirst { it.number == focusSongNumber }
        if (idx < 0) return@LaunchedEffect
        scrolledFocusNonce = focusNonce
        runCatching {
          if (isTablet) songsListState.animateScrollToItem(idx)
          else mediaListState.animateScrollToItem(2 + idx)
        }
      }
    }
  }

  fun playItem(item: RemoteMediaItem, showTitle: Boolean = false) {
    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    post(
      "/api/video",
      JSONObject().putAll(
        "action" to "play",
        "id" to item.id,
        "sourceId" to item.sourceId.ifBlank { item.id },
        "url" to item.playUrl,
        "title" to item.title.ifBlank { item.name },
        "poster" to item.poster,
        "duration" to item.durationSeconds,
        "type" to item.type,
        "sectionKey" to "media",
        // Título atômico no play (bloco 19): 1ª exibição da imagem já
        // nasce com título, sem 2º POST setTitle depois da sessão.
        "showTitle" to showTitle,
      ),
      item.title.ifBlank { item.name },
    )
  }

  // Fallback p/ servidor antigo (ignora showTitle no play): setTitle
  // quando a sessão REAL chega — nunca na sessão otimista preview-*.
  var pendingShowTitleForKey by remember { mutableStateOf<String?>(null) }
  // Identidade (sourceId) da imagem NO AR quando o desejo é dela e
  // ela pode não estar na lista (ex. mídia de parte): a fila mira
  // quem está no ar, nunca a pré-selecionada (bloco 25).
  var pendingTitleSourceId by remember { mutableStateOf<String?>(null) }
  var pendingTitleVisible by remember { mutableStateOf(true) }
  LaunchedEffect(pendingShowTitleForKey, pendingTitleSourceId) {
    if (pendingShowTitleForKey != null || pendingTitleSourceId != null) {
      // Play com resolve de link pode levar até o timeout do
      // servidor (20 s): desejo de ocultar não pode expirar antes.
      delay(20_000)
      pendingShowTitleForKey = null
      pendingTitleSourceId = null
    }
  }
  LaunchedEffect(
    pendingShowTitleForKey, pendingTitleSourceId, anyOnAir, video.sourceId, video.sessionId,
  ) {
    if (pendingShowTitleForKey == null && pendingTitleSourceId == null) {
      return@LaunchedEffect
    }
    val target = allItems.firstOrNull { it.key == pendingShowTitleForKey }
    val isNowOnAir =
      anyOnAir &&
        ((target != null && mediaItemMatchesOnAir(video.sourceId, target)) ||
          (pendingTitleSourceId != null && pendingTitleSourceId == video.sourceId))
    if (isNowOnAir && video.sessionId.isNotBlank() && !video.sessionId.startsWith("preview-")) {
      // Só aplica se o servidor ainda não está no desejo (bloco 23):
      // fallback cego ressuscitava título que o usuário já tirou.
      val want = pendingTitleVisible
      pendingShowTitleForKey = null
      pendingTitleSourceId = null
      if (video.showTitle != want) {
        post(
          "/api/video",
          JSONObject().putAll(
            "action" to "setTitle",
            "visible" to want,
            "sessionId" to video.sessionId,
          ),
          if (want) context.str(R.string.media_title_visible)
          else context.str(R.string.media_state_title_hidden),
        )
      }
    }
  }

  // Verdade do overlay (bloco 25): título da imagem NO AR, mesmo com
  // outra pré-selecionada. Com desejo pendente na sessão otimista, o
  // rótulo já mostra o desejo (toque responde na hora) e o setTitle
  // real pousa quando a sessão chega — sem POST preview-* que o
  // servidor descarta em silêncio deixando app x overlay divergentes.
  val pendingTitleTarget =
    pendingShowTitleForKey?.let { key -> allItems.firstOrNull { it.key == key } }
  val pendingTitleForOnAir =
    anyOnAir &&
      ((pendingTitleTarget != null &&
        mediaItemMatchesOnAir(video.sourceId, pendingTitleTarget)) ||
        (pendingTitleSourceId != null && pendingTitleSourceId == video.sourceId))
  val displayTitleOnAir =
    if (pendingTitleForOnAir) {
      pendingTitleVisible && video.mediaType == "image"
    } else {
      mediaTitleVisibleOnAir(anyOnAir, video)
    }

  fun toggleMediaTitle(item: RemoteMediaItem) {
    if (
      !displayTitleOnAir && !pendingTitleForOnAir &&
        (!item.isImage || !item.available)
    ) {
      return
    }
    val itemOnAir = anyOnAir && mediaItemMatchesOnAir(video.sourceId, item)
    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    when (
      mediaTitleToggleAction(
        itemOnAir, displayTitleOnAir, video.sessionId, pendingTitleForOnAir,
      )
    ) {
      MediaTitleToggleAction.PLAY_WITH_TITLE -> {
        pendingShowTitleForKey = item.key
        pendingTitleSourceId = null
        pendingTitleVisible = true
        playItem(item, showTitle = true)
      }
      MediaTitleToggleAction.QUEUE_FOR_REAL_SESSION -> {
        // Fila mira a imagem NO AR (A), não a pré-selecionada (B):
        // mirar B nunca aplicava (B não entrava no ar) e o título
        // de A ficava no overlay com o app dizendo oculto.
        val onAirItem =
          if (itemOnAir) {
            item
          } else {
            allItems.firstOrNull { mediaItemMatchesOnAir(video.sourceId, it) }
          }
        pendingShowTitleForKey = onAirItem?.key
        pendingTitleSourceId = video.sourceId.ifBlank { null }
        pendingTitleVisible = !displayTitleOnAir
        onNotice(
          context.str(
            if (pendingTitleVisible) R.string.media_title_visible
            else R.string.media_state_title_hidden
          )
        )
      }
      MediaTitleToggleAction.HIDE_ON_AIR, MediaTitleToggleAction.SET_TITLE -> {
        val visible = !displayTitleOnAir
        pendingShowTitleForKey = null
        pendingTitleSourceId = null
        post(
          "/api/video",
          JSONObject().putAll(
            "action" to "setTitle",
            "visible" to visible,
            "sessionId" to video.sessionId,
          ),
          if (visible) context.str(R.string.media_title_visible)
          else context.str(R.string.media_state_title_hidden),
        )
      }
    }
  }

  fun stepMediaSelection(offset: Int) {
    if (items.size < 2) return
    val baseIdx = items.indexOfFirst { it.key == selected?.key }.coerceAtLeast(0)
    val next = items[(baseIdx + offset + items.size) % items.size]
    selectedKey = next.key
    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    if (anyOnAir) {
      onNotice(context.str(R.string.media_selected_swap_toast, next.title.ifBlank { next.name }))
    }
  }

  val mediaItemCard: @Composable (RemoteMediaItem, Modifier) -> Unit = { item, cardModifier ->
    val onAir = anyOnAir && mediaItemMatchesOnAir(video.sourceId, item)
    val isSel = selectedKey == item.key && !onAir
    val cardBg =
      when {
        onAir -> MaterialTheme.colorScheme.primaryContainer
        isSel -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surface
      }
    val cardFg =
      if (onAir || isSel) bestOnColor(cardBg)
      else MaterialTheme.colorScheme.onSurface
    val cardSubFg =
      if (onAir || isSel) ensureContrast(MaterialTheme.colorScheme.onSurfaceVariant, cardBg, 4.5f)
      else MaterialTheme.colorScheme.onSurfaceVariant
    val stateLabel =
      when {
        onAir && video.showTitle ->
          "${context.str(R.string.a11y_state_on_air)}, ${context.str(R.string.a11y_state_title_visible)}"
        onAir -> context.str(R.string.a11y_state_on_air)
        isSel -> context.str(R.string.a11y_state_selected)
        else -> null
      }
    Card(
      shape = RoundedCornerShape(PanelRadius.card),
      colors = CardDefaults.cardColors(containerColor = cardBg, contentColor = cardFg),
      border =
        when {
          onAir -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
          isSel -> BorderStroke(1.5.dp, ext.ministry)
          else -> glassBorder()
        },
      elevation = CardDefaults.cardElevation(defaultElevation = if (onAir) 2.dp else 1.dp),
      modifier =
        cardModifier
          .semantics { if (stateLabel != null) stateDescription = stateLabel }
          .combinedClickable(
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              selectedKey = item.key
            },
            onLongClick = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              details = item
            },
            onLongClickLabel = context.str(R.string.common_details),
          ),
    ) {
      Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
          Modifier.fillMaxWidth().height(72.dp)
            .clip(RoundedCornerShape(PanelRadius.floating))
            .background(MediaStageBg)
        ) {
          MediaPreviewImage(
            host = host,
            raw = if (item.isImage) item.playUrl.ifBlank { item.poster } else item.poster,
            isImage = item.isImage,
            title = item.title,
          )
        }
        Text(
          item.title.ifBlank { item.name },
          fontWeight = FontWeight.Bold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          color = cardFg,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
          val pillBg = if (onAir) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
          val pillFg = bestOnColor(pillBg)
          Surface(
            shape = RoundedCornerShape(PanelRadius.pill),
            color = pillBg,
            contentColor = pillFg,
          ) {
            Text(
              when {
                onAir -> context.str(R.string.seal_on_air)
                item.available -> context.str(R.string.media_local)
                else -> context.str(R.string.media_online)
              },
              Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
              color = pillFg,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
            )
          }
          if (item.durationSeconds > 0) {
            Text(
              fmt(item.durationSeconds),
              fontSize = 11.sp,
              color = cardSubFg,
              style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            )
          }
        }
      }
    }
  }

  val mediaGrid: @Composable (Modifier) -> Unit = { mod ->
    LazyVerticalGrid(
      columns = GridCells.Adaptive(if (isTablet) 180.dp else 150.dp),
      state = mediaGridState,
      modifier = mod,
      contentPadding = PaddingValues(bottom = 8.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      items(items, key = { it.key }, contentType = { "media" }) { item ->
        mediaItemCard(item, Modifier.fillMaxWidth())
      }
    }
  }

  val mediaDetailBody: @Composable () -> Unit = {
    if (anyOnAir) {
      Card(
        shape = RoundedCornerShape(PanelRadius.card),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, ext.tealAccent),
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
      ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(video.title.ifBlank { context.str(R.string.phase_media) }, fontWeight = FontWeight.Bold, maxLines = 1)
          // Posição interpolada pela âncora única entre telemetrias,
          // sem voltar quando a telemetria chega atrasada.
          val effDur = if (imageOnAir) 0.0 else effectiveMediaDurationSeconds(s)
          val livePos = clock.mediaPositionSeconds(video.sessionId, video.currentTimeSeconds)
            .coerceIn(0.0, if (effDur > 0) effDur else Double.MAX_VALUE)
          if (!imageOnAir) {
            Text(
              if (effDur > 0) "${fmt(livePos.toInt())} / ${fmt(effDur.toInt())}"
              else fmt(livePos.toInt()),
              style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            )
          }
          if (effDur > 0) {
            var seekPos by remember(video.sessionId) { mutableStateOf<Float?>(null) }
            // Otimista: segura o alvo do seek até o servidor confirmar
            // (antes soltava na hora e o slider VOLTAVA p/ posição velha).
            var seekHold by remember(video.sessionId) { mutableStateOf<Pair<Float, Long>?>(null) }
            LaunchedEffect(video.currentTimeSeconds, seekHold) {
              val hold = seekHold ?: return@LaunchedEffect
              val serverFrac = (video.currentTimeSeconds / effDur).toFloat()
              if (kotlin.math.abs(serverFrac - hold.first) < 0.02f) {
                seekHold = null
                return@LaunchedEffect
              }
              // Libera pelo relógio: currentTimeSeconds é excluído do
              // visibleChanged da telemetria e pode nunca mudar no
              // state — sem o delay o hold congelava o slider p/ sempre.
              delay((hold.second + 4_000L - System.currentTimeMillis()).coerceAtLeast(0L))
              if (seekHold == hold) seekHold = null
            }
            Text(context.str(R.string.media_position), style = MaterialTheme.typography.labelMedium)
            Slider(
              value = seekPos ?: seekHold?.first
                ?: (livePos / effDur).toFloat().coerceIn(0f, 1f),
              onValueChange = { seekPos = it },
              onValueChangeFinished = {
                if (canOperate) seekPos?.let { frac ->
                  seekHold = frac to System.currentTimeMillis()
                  clock.notePendingSeek(video.sessionId, frac * effDur, video.playing)
                  post(
                    "/api/video",
                    JSONObject().putAll(
                      "action" to "seek",
                      "position" to frac * effDur,
                      "sessionId" to video.sessionId,
                    ),
                    null,
                  )
                }
                seekPos = null
              },
              enabled = canOperate,
            )
            var vol by remember(video.sessionId) { mutableStateOf<Float?>(null) }
            var volHold by remember(video.sessionId) { mutableStateOf<Pair<Float, Long>?>(null) }
            LaunchedEffect(video.volume, volHold) {
              val hold = volHold ?: return@LaunchedEffect
              if (kotlin.math.abs(video.volume - hold.first) <= 1f ||
                System.currentTimeMillis() - hold.second > 4_000L
              ) volHold = null
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.AutoMirrored.Rounded.VolumeUp, stringResource(R.string.media_volume_cd))
              Slider(
                value = vol ?: volHold?.first ?: video.volume.toFloat().coerceIn(0f, 100f),
                onValueChange = { vol = it },
                onValueChangeFinished = {
                  if (canOperate) vol?.let { v ->
                    volHold = v to System.currentTimeMillis()
                    post(
                      "/api/video",
                      JSONObject().putAll(
                        "action" to "volume",
                        "volume" to v.toInt(),
                        "sessionId" to video.sessionId,
                      ),
                      null,
                    )
                  }
                  vol = null
                },
                valueRange = 0f..100f,
                enabled = canOperate,
                modifier = Modifier.weight(1f),
              )
              Text(
                "${(vol ?: volHold?.first ?: video.volume.toFloat()).toInt()}%",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
              )
            }
          }
          if (canOperate) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              if (!imageOnAir) {
              OutlinedButton(
                onClick = {
                  val target =
                    (clock.mediaPositionSeconds(video.sessionId, video.currentTimeSeconds) - 10)
                      .coerceAtLeast(0.0)
                  clock.notePendingSeek(video.sessionId, target, video.playing)
                  post(
                    "/api/video",
                    JSONObject().putAll(
                      "action" to "seek",
                      "position" to target,
                      "sessionId" to video.sessionId,
                    ),
                    null,
                  )
                },
                shape = RoundedCornerShape(PanelRadius.button),
                contentPadding = PaddingValues(horizontal = 6.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
              ) { Text("−10s", maxLines = 1) }
              Button(
                onClick = {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
              ) {
                Icon(
                  if (video.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                  contentDescription = stringResource(
                    if (video.playing) R.string.no_air_bar_pause_cd else R.string.no_air_bar_resume_cd
                  ),
                )
              }
              OutlinedButton(
                onClick = {
                  val target =
                    clock.mediaPositionSeconds(video.sessionId, video.currentTimeSeconds) + 15
                  clock.notePendingSeek(video.sessionId, target, video.playing)
                  post(
                    "/api/video",
                    JSONObject().putAll(
                      "action" to "seek",
                      "position" to target,
                      "sessionId" to video.sessionId,
                    ),
                    null,
                  )
                },
                shape = RoundedCornerShape(PanelRadius.button),
                contentPadding = PaddingValues(horizontal = 6.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
              ) { Text("+15s", maxLines = 1) }
              }
              OutlinedButton(
                onClick = {
                  liveConfirm = LiveMediaConfirm.Hide(video.title.ifBlank { context.str(R.string.phase_media) })
                },
                shape = RoundedCornerShape(PanelRadius.button),
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
              ) { Icon(Icons.Rounded.Stop, context.str(R.string.media_stop_cd)) }
            }
          }
        }
      }
    }
    selected?.let { sel ->
      val selOnAir = anyOnAir && mediaItemMatchesOnAir(video.sourceId, sel)
      Card(
        shape = RoundedCornerShape(PanelRadius.card),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = glassBorder(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
          .animateContentSize(tween(STANDARD, easing = Ease))
          .combinedClickable(
            onClick = {},
            onLongClick = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              details = sel
            },
            onDoubleClick = {
              if (canOperate && !selOnAir) {
                if (anyOnAir) {
                  liveConfirm = LiveMediaConfirm.Swap(
                    video.title.ifBlank { context.str(R.string.phase_media) },
                    sel,
                  )
                } else {
                  playItem(sel)
                }
              }
            },
          ),
      ) {
        Column {
          Box(
            Modifier.fillMaxWidth()
              .height(if (isTablet) 220.dp else 132.dp)
              .background(MediaStageBg)
              .clickable(onClickLabel = context.str(R.string.media_fullscreen_cd)) { fullscreenItem = selected; fullscreenPreview = true }
              .testTag("media_preview_fullscreen_tap")
              .pointerInput(items.size, sel.key) {
                if (items.size < 2) return@pointerInput
                var totalDrag = 0f
                detectHorizontalDragGestures(
                  onDragStart = { totalDrag = 0f },
                  onHorizontalDrag = { _, dragAmount -> totalDrag += dragAmount },
                  onDragEnd = {
                    if (totalDrag <= -64f) stepMediaSelection(1)
                    else if (totalDrag >= 64f) stepMediaSelection(-1)
                    totalDrag = 0f
                  },
                )
              },
          ) {
            Crossfade(sel.key, animationSpec = tween(STANDARD, easing = Ease), label = "preview") { _ ->
              MediaPreviewImage(host, sel)
            }
            // Maximizar (igual painel): botão + toque no preview.
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = Color(0x99171A1B),
              contentColor = Color(0xFFF4F1EA),
              modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            ) {
              IconButton(
                onClick = { fullscreenItem = selected; fullscreenPreview = true },
                modifier = Modifier.size(48.dp).testTag("media_preview_fullscreen_button"),
              ) {
                Icon(
                  Icons.Rounded.Fullscreen,
                  contentDescription = context.str(R.string.media_fullscreen_cd),
                )
              }
            }
            if (selOnAir) {
              // Tempo ao vivo sobre o preview (mesma âncora da barra No ar).
              val effDur = effectiveMediaDurationSeconds(s)
              val pos = clock.mediaPositionSeconds(video.sessionId, video.currentTimeSeconds)
              Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0x99171A1B),
                contentColor = Color(0xFFF4F1EA),
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
              ) {
                Text(
                  if (effDur > 0) "${fmt(pos.toInt().coerceAtLeast(0))} / ${fmt(effDur.toInt())}"
                  else fmt(pos.toInt().coerceAtLeast(0)),
                  Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                  fontWeight = FontWeight.Bold,
                  fontSize = 12.sp,
                  style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                )
              }
              val badgeBg = MaterialTheme.colorScheme.primary
              val badgeFg = bestOnColor(badgeBg)
              Surface(
                shape = RoundedCornerShape(PanelRadius.pill),
                color = badgeBg,
                contentColor = badgeFg,
                modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
              ) {
                Text(
                  context.str(R.string.seal_on_air),
                  Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                  color = badgeFg,
                  fontWeight = FontWeight.Bold,
                  fontSize = 12.sp,
                )
              }
            }
          }
          Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              sel.title.ifBlank { sel.name },
              fontWeight = FontWeight.Bold,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              listOfNotNull(
                if (sel.isImage) context.str(R.string.media_image) else context.str(R.string.media_video),
                sel.partTitle.ifBlank { null },
                if (sel.durationSeconds > 0) fmt(sel.durationSeconds) else null,
                if (sel.available) context.str(R.string.media_local) else context.str(R.string.media_online),
                if (selOnAir) context.str(R.string.media_on_air_suffix) else null,
              ).joinToString(" · "),
              style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
    if (canOperate && selected != null) {
      val onAir = anyOnAir && mediaItemMatchesOnAir(video.sourceId, selected)
      val titleOn = displayTitleOnAir
      val selIdx = items.indexOfFirst { it.key == selected.key }
      Column(
        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        // Bloco 18 paridade: recuperar mídia oficial indisponível.
        if (selected.official && !selected.available) {
          OutlinedButton(
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              post(
                "/api/media",
                JSONObject().putAll(
                  "action" to "restoreOfficial",
                  "sourceId" to selected.sourceId,
                ),
                context.str(R.string.media_restored),
              )
            },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
              .testTag("media_restore_official_button"),
          ) { Text(context.str(R.string.media_restore_official), fontWeight = FontWeight.Bold) }
        }
        Row(
          Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          MediaStatePill(
            label = if (anyOnAir) context.str(R.string.seal_on_air) else context.str(R.string.media_state_hidden),
            active = anyOnAir,
            modifier = Modifier.weight(1f),
          )
          MediaStatePill(
            label = if (titleOn) context.str(R.string.media_title_visible) else context.str(R.string.media_state_title_hidden),
            active = titleOn,
            modifier = Modifier.weight(1f),
          )
        }
        Row(
          Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Surface(
            shape = RoundedCornerShape(PanelRadius.button),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, ext.hairline),
            modifier = Modifier.weight(1f),
          ) {
            Row(
              Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              IconButton(
                onClick = { stepMediaSelection(-1) },
                enabled = items.size > 1,
                modifier = Modifier.testTag("media_prev_button"),
              ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, context.str(R.string.media_prev)) }
              Text(
                if (items.isNotEmpty() && selIdx >= 0) "${selIdx + 1} / ${items.size}" else "—",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
              )
              IconButton(
                onClick = { stepMediaSelection(1) },
                enabled = items.size > 1,
                modifier = Modifier.testTag("media_next_button"),
              ) { Icon(Icons.AutoMirrored.Rounded.ArrowForward, context.str(R.string.media_next)) }
            }
          }
          OutlinedButton(
            onClick = { details = selected },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.heightIn(min = 48.dp).testTag("media_details_button"),
          ) {
            Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(context.str(R.string.common_details), maxLines = 1)
          }
        }
      }
    }
  }

  // Barra fixa de cenas ("Exibir" + "Exibir título"), sempre visível como .media-show-bar no /remote.
  val mediaShowBar: @Composable () -> Unit = {
    if (canOperate && selected != null) {
      val onAir = anyOnAir && mediaItemMatchesOnAir(video.sourceId, selected)
      val titleOn = displayTitleOnAir
      val canToggleTitle = titleOn || (selected.isImage && selected.available)
      // Sem container/divisor: só os botões flutuando sobre a lista
      // (fundo sólido atrás era a queixa; vãos mostram o conteúdo).
      Row(
          Modifier.then(if (isLandscape && !isTablet) Modifier.widthIn(max = 300.dp) else Modifier.fillMaxWidth().widthIn(max = 560.dp)).testTag("media_show_bar"),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          AnimatedVisibility(
            visible = !isTablet && canUndo,
            enter = fadeIn(tween(QUICK, easing = Ease)),
            exit = fadeOut(tween(QUICK, easing = Ease)),
          ) {
            val undoBg = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = glassAlpha(reduceTransparency))
            val undoFg = bestOnColor(undoBg)
            FilledTonalIconButton(
              onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onUndo()
              },
              colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = undoBg,
                contentColor = undoFg,
              ),
              modifier = Modifier.size(58.dp).testTag("media_undo_button"),
            ) {
              Icon(
                Icons.AutoMirrored.Rounded.Undo,
                contentDescription = stringResource(R.string.undo_action),
              )
            }
          }
          MediaSceneButton(
            label = when {
              onAir -> context.str(R.string.seal_on_air)
              anyOnAir -> context.str(R.string.media_update)
              else -> context.str(R.string.media_show_action)
            },
            hint = when {
              onAir -> context.str(R.string.media_show_hint_hide)
              anyOnAir -> context.str(R.string.media_show_hint_swap)
              else -> context.str(R.string.media_show_hint_selected)
            },
            icon = Icons.Rounded.PlayArrow,
            active = onAir,
            enabled = true,
            onClick = {
              when {
                onAir -> liveConfirm = LiveMediaConfirm.Hide(video.title.ifBlank { context.str(R.string.phase_media) })
                anyOnAir -> liveConfirm = LiveMediaConfirm.Swap(video.title.ifBlank { context.str(R.string.phase_media) }, selected)
                else -> playItem(selected)
              }
            },
            modifier = Modifier.weight(1f),
            testTag = "media_show_button",
            floating = true,
            reduceTransparency = reduceTransparency,
          )
          MediaSceneButton(
            label = if (titleOn) context.str(R.string.media_title_visible) else context.str(R.string.media_show_title),
            hint = when {
              titleOn -> context.str(R.string.media_title_tap_hide)
              !selected.isImage -> context.str(R.string.media_title_images_only)
              !selected.available -> context.str(R.string.media_unavailable)
              else -> context.str(R.string.media_state_title_hidden)
            },
            icon = Icons.Rounded.Title,
            active = titleOn,
            enabled = canToggleTitle,
            onClick = { toggleMediaTitle(selected) },
            modifier = Modifier.weight(1f),
            testTag = "media_title_button",
            floating = true,
            reduceTransparency = reduceTransparency,
          )
      }
    }
  }

  val searchAndHeaderBlock: @Composable () -> Unit = {
    OutlinedTextField(
      value = query,
      onValueChange = { query = it },
      label = { Text(context.str(R.string.media_search)) },
      singleLine = true,
      shape = RoundedCornerShape(PanelRadius.button),
      leadingIcon = { Icon(Icons.Rounded.Search, null) },
      trailingIcon =
        if (query.isNotEmpty()) {
          {
            IconButton(onClick = { query = "" }) {
              Icon(Icons.Rounded.Close, stringResource(R.string.media_clear_search_cd))
            }
          }
        } else null,
      modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
    if (allItems.isNotEmpty() && items.isEmpty()) {
      Text(
        context.str(R.string.media_none_found),
        Modifier.padding(vertical = 8.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    if (meetingIsWeekend(s)) {
      Spacer(Modifier.height(8.dp))
      OpeningSongRow(s, onOpenSong)
    }
  }

  val songCard: @Composable (com.example.core.RemoteSong) -> Unit = { song ->
    val isSearchFocus =
      focusNonce > 0 && focusSongNumber >= 0 &&
        song.number == focusSongNumber && song.occurrence == focusSongOccurrence
    Card(
      shape = RoundedCornerShape(PanelRadius.card),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      border = if (isSearchFocus) BorderStroke(2.dp, ext.tealAccent) else glassBorder(),
      elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
      modifier =
        Modifier.fillMaxWidth()
          .testTag(if (isSearchFocus) "song_search_focus" else "song_card_${song.number}_${song.occurrence}")
          .semantics {
            if (isSearchFocus) {
              stateDescription = context.str(R.string.search_highlighted_state)
            }
          },
    ) {
      Row(
        Modifier.padding(12.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.primaryContainer),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(20.dp),
          )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
          Text(
            songLabel(context, song.number, song.title),
            modifier = Modifier.fillMaxWidth(),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          if (song.durationSeconds > 0) {
            Text(
              fmt(song.durationSeconds),
              style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            )
          }
        }
        if (canOperate) {
          Button(
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              post(
                "/api/video",
                JSONObject().putAll(
                  "action" to "play",
                  "id" to song.id,
                  "sourceId" to song.sourceId.ifBlank { song.id },
                  "url" to song.url.ifBlank { song.videoUrl },
                  "title" to song.title,
                  "poster" to song.poster,
                  "duration" to song.durationSeconds,
                  "sectionKey" to "song",
                ),
                song.title,
              )
            },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.heightIn(min = 48.dp),
          ) { Text(context.str(R.string.media_play)) }
        }
      }
    }
  }

  val mediaActionsHeader: @Composable () -> Unit = {
    val filterOptions = listOf(
      MediaTypeFilter.ALL to R.string.media_filter_all,
      MediaTypeFilter.VIDEO to R.string.media_filter_videos,
      MediaTypeFilter.IMAGE to R.string.media_filter_images,
    )
    PanelSegmentedControl(
      labels = filterOptions.map { stringResource(it.second) },
      selectedIndex = filterOptions.indexOfFirst { it.first == typeFilter }.coerceAtLeast(0),
      onSelect = { idx -> typeFilter = filterOptions[idx].first },
      itemTestTags = listOf("media_filter_all", "media_filter_videos", "media_filter_images"),
      modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.weight(1f)) { SectionTitle(context.str(R.string.media_show)) }
      Text(
        stringResource(R.string.media_items_count, items.size),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    // Bloco 29: pílulas sob a busca na mesma caixa do campo (65 dp).
    Row(
      Modifier.fillMaxWidth().padding(bottom = 8.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      if (canOperate) {
        OutlinedButton(
          onClick = { editorTarget = null; showEditor = true },
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.weight(1f).heightIn(min = PanelControl.fieldBoxHeight).testTag("media_add_button"),
          contentPadding = PaddingValues(horizontal = 4.dp),
        ) { Text(context.str(R.string.common_add), fontSize = 13.sp, maxLines = 1) }
        OutlinedButton(
          onClick = { editorTarget = selected; showEditor = true },
          enabled = selected != null,
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.weight(1f).heightIn(min = PanelControl.fieldBoxHeight).testTag("media_edit_button"),
          contentPadding = PaddingValues(horizontal = 4.dp),
        ) { Text(context.str(R.string.common_edit), fontSize = 13.sp, maxLines = 1) }
        OutlinedButton(
          onClick = { deleteTarget = selected },
          enabled = mediaCanDelete(selected),
          shape = RoundedCornerShape(PanelRadius.button),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = ext.wine),
          modifier = Modifier.weight(1f).heightIn(min = PanelControl.fieldBoxHeight).testTag("media_delete_button"),
          contentPadding = PaddingValues(horizontal = 4.dp),
        ) { Text(context.str(R.string.common_delete), fontSize = 13.sp, maxLines = 1) }
      }
      OutlinedButton(
        onClick = { showOverview = true },
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.weight(1f).heightIn(min = PanelControl.fieldBoxHeight).testTag("media_overview_button"),
        contentPadding = PaddingValues(horizontal = 4.dp),
      ) { Text(context.str(R.string.media_overview), fontSize = 13.sp, maxLines = 1) }
    }
    if (canOperate && selected?.official == true) {
      Text(
        context.str(R.string.media_official_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
      )
    }
  }

  RemotePullToRefresh(
    isRefreshing = isRefreshing,
    onRefresh = onPullRefresh,
    enabled = pullRefreshEnabled,
    testTag = "media_pull_refresh",
    indicatorTopPadding = topPadding,
    statusLabel = pullRefreshStatus,
  ) {
  Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
    if (isTablet) {
      Spacer(Modifier.height(topPadding))
      searchAndHeaderBlock()
      SectionTitle(context.str(R.string.media_songs))
      LazyColumn(
        state = songsListState,
        modifier = Modifier.heightIn(max = 220.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        itemsIndexed(
          songs,
          key = { idx, song -> "song:$idx:${song.id}:${song.number}:${song.occurrence}" },
          contentType = { _, _ -> "song" },
        ) { _, song -> songCard(song) }
      }
      mediaActionsHeader()
      Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (allItems.isEmpty()) {
          // Vazio rolável: sem isto o pull-to-refresh não tem gesto
          // justamente quando não há mídia (bloco 42).
          LazyColumn(Modifier.weight(1f).fillMaxSize()) {
            item(key = "media_empty_state_tablet", contentType = "empty") {
              Box(
                Modifier.fillParentMaxHeight().fillMaxWidth(),
                contentAlignment = Alignment.Center,
              ) {
                EmptyStateCard(
                  icon = Icons.Rounded.Image,
                  title = context.str(R.string.empty_media_title),
                  body = context.str(R.string.empty_media_body),
                  actionLabel = if (canOperate) context.str(R.string.empty_media_cta) else null,
                  onAction = if (canOperate) ({ editorTarget = null; showEditor = true }) else null,
                  modifier = Modifier.testTag("empty_media_card"),
                )
              }
            }
          }
        } else {
          mediaGrid(Modifier.weight(1f).fillMaxSize())
        }
        Box(Modifier.width(400.dp).fillMaxSize()) {
          Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
              .padding(bottom = bottomPadding + 84.dp)
          ) {
            mediaDetailBody()
          }
          Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
              .padding(bottom = 12.dp)
          ) { FloatingActionBarEntrance { mediaShowBar() } }
        }
      }
    } else {
      val rows = remember(items) { items.chunked(2) }
      Box(Modifier.weight(1f).fillMaxWidth()) {
      LazyColumn(
        state = mediaListState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
          top = topPadding,
          bottom = if (canOperate && selected != null) bottomPadding + 72.dp else bottomPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        item(key = "media_search_head", contentType = "search") { searchAndHeaderBlock() }
        item(key = "media_songs_title", contentType = "section") { SectionTitle(context.str(R.string.media_songs)) }
        itemsIndexed(
          songs,
          key = { idx, song -> "song:$idx:${song.id}:${song.number}:${song.occurrence}" },
          contentType = { _, _ -> "song" },
        ) { _, song -> songCard(song) }
        item(key = "media_actions_head", contentType = "actions") { mediaActionsHeader() }
        if (allItems.isEmpty()) {
          item(key = "media_empty_state", contentType = "empty") {
            EmptyStateCard(
              icon = Icons.Rounded.Image,
              title = context.str(R.string.empty_media_title),
              body = context.str(R.string.empty_media_body),
              actionLabel = if (canOperate) context.str(R.string.empty_media_cta) else null,
              onAction = if (canOperate) ({ editorTarget = null; showEditor = true }) else null,
              modifier = Modifier.testTag("empty_media_card"),
            )
          }
        } else {
          if (selected != null || anyOnAir) {
            item(key = "media_detail_body", contentType = "detail") { mediaDetailBody() }
          }
          items(rows, key = { row -> row.first().key }, contentType = { "media_row" }) { pair ->
            Row(
              Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              pair.forEach { item ->
                mediaItemCard(item, Modifier.weight(1f))
              }
              if (pair.size == 1) {
                Spacer(Modifier.weight(1f))
              }
            }
          }
        }
      }
      Box(
        Modifier.align(if (isLandscape) Alignment.BottomEnd else Alignment.BottomCenter)
          .then(if (isLandscape) Modifier.widthIn(max = 420.dp) else Modifier.fillMaxWidth())
          .padding(
            start = if (isLandscape) 8.dp else 0.dp,
            end = if (isLandscape) 12.dp else 0.dp,
            bottom = if (isLandscape) 12.dp else (bottomPadding - 16.dp).coerceAtLeast(0.dp),
          )
      ) { FloatingActionBarEntrance { mediaShowBar() } }
      }
    }
  }


  }

  // Preview maximizado (tela cheia, igual painel): toque no preview ou
  // botão ⛶ abre; sair fácil — voltar, botão fechar, arrastar p/ baixo
  // ou toque alterna controles. Tempo/controles na mesma âncora única.
  val fullscreenSel = if (fullscreenPreview) fullscreenItem ?: selected else null
  if (fullscreenSel != null) {
    // Foto/mídia fixada na abertura: SSE/seleção não trocam o preview.
    val sel = fullscreenSel
    val selOnAir = anyOnAir && mediaItemMatchesOnAir(video.sourceId, sel)
    var controlsVisible by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    val fsBarColor = Color(0xFF171A1B).copy(alpha = glassAlpha(reduceTransparency))
    androidx.compose.ui.window.Dialog(
      onDismissRequest = { fullscreenPreview = false },
      properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
      LocalizedSheetContent(context) {
      Box(
        Modifier.fillMaxSize().background(Color(0xFF0E1011))
          .testTag("media_preview_fullscreen"),
      ) {
        // Gestos num dono só (bloco 16): toque alterna controles,
        // duplo toque/pinça zoom, arrastar-pra-baixo fecha — sem o
        // clickable+drag do pai brigando com o zoom.
        ZoomableMediaBox(
          Modifier.fillMaxSize(),
          onZoomed = { zoomed = it },
          onTap = { controlsVisible = !controlsVisible },
          onSwipeDown = { fullscreenPreview = false },
        ) {
          MediaPreviewImage(host, sel)
        }
        AnimatedVisibility(
          visible = controlsVisible,
          enter = fadeIn(tween(QUICK, easing = Ease)),
          exit = fadeOut(tween(QUICK, easing = Ease)),
          modifier = Modifier.align(Alignment.TopCenter),
        ) {
          Row(
            Modifier.widthIn(max = 720.dp).fillMaxWidth()
              .statusBarsPadding()
              .padding(horizontal = 12.dp, vertical = 8.dp)
              .clip(RoundedCornerShape(999.dp))
              .background(fsBarColor)
              .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            IconButton(
              onClick = { fullscreenPreview = false },
              modifier = Modifier.size(48.dp).testTag("media_preview_fullscreen_close"),
            ) {
              Icon(
                Icons.Rounded.Close,
                contentDescription = context.str(R.string.nav_back_cd),
                tint = Color(0xFFF4F1EA),
              )
            }
            Text(
              sel.title.ifBlank { sel.name },
              color = Color(0xFFF4F1EA),
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
            if (selOnAir) {
              Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primary,
                contentColor = bestOnColor(MaterialTheme.colorScheme.primary),
              ) {
                Text(
                  context.str(R.string.seal_on_air),
                  Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                  fontWeight = FontWeight.Bold,
                  fontSize = 12.sp,
                )
              }
            }
          }
        }
        AnimatedVisibility(
          visible = controlsVisible,
          enter = fadeIn(tween(QUICK, easing = Ease)),
          exit = fadeOut(tween(QUICK, easing = Ease)),
          modifier = Modifier.align(Alignment.BottomCenter),
        ) {
          Column(
            Modifier.widthIn(max = 720.dp).fillMaxWidth()
              .navigationBarsPadding()
              .padding(horizontal = 12.dp, vertical = 8.dp)
              .clip(RoundedCornerShape(28.dp))
              .background(fsBarColor)
              .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            if (selOnAir) {
              val effDur = if (imageOnAir) 0.0 else effectiveMediaDurationSeconds(s)
              val pos = clock.mediaPositionSeconds(video.sessionId, video.currentTimeSeconds)
                .coerceIn(0.0, if (effDur > 0) effDur else Double.MAX_VALUE)
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                if (!imageOnAir) {
                  Text(
                    if (effDur > 0) "${fmt(pos.toInt().coerceAtLeast(0))} / ${fmt(effDur.toInt())}"
                    else fmt(pos.toInt().coerceAtLeast(0)),
                    color = Color(0xFFF4F1EA),
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    modifier = Modifier.testTag("media_fullscreen_time"),
                  )
                }
                if (effDur > 0) {
                  var seekPos by remember(video.sessionId) { mutableStateOf<Float?>(null) }
                  var seekHold by remember(video.sessionId) {
                    mutableStateOf<Pair<Float, Long>?>(null)
                  }
                  LaunchedEffect(video.currentTimeSeconds, seekHold) {
                    val hold = seekHold ?: return@LaunchedEffect
                    val serverFrac = (video.currentTimeSeconds / effDur).toFloat()
                    if (kotlin.math.abs(serverFrac - hold.first) < 0.02f) {
                      seekHold = null
                      return@LaunchedEffect
                    }
                    // Libera pelo relógio: currentTimeSeconds é excluído do
                    // visibleChanged da telemetria e pode nunca mudar no
                    // state — sem o delay o hold congelava o slider p/ sempre.
                    delay((hold.second + 4_000L - System.currentTimeMillis()).coerceAtLeast(0L))
                    if (seekHold == hold) seekHold = null
                  }
                  Slider(
                    value = seekPos ?: seekHold?.first
                      ?: (pos / effDur).toFloat().coerceIn(0f, 1f),
                    onValueChange = { seekPos = it },
                    onValueChangeFinished = {
                      if (canOperate) seekPos?.let { frac ->
                        seekHold = frac to System.currentTimeMillis()
                        clock.notePendingSeek(video.sessionId, frac * effDur, video.playing)
                        post(
                          "/api/video",
                          JSONObject().putAll(
                            "action" to "seek",
                            "position" to frac * effDur,
                            "sessionId" to video.sessionId,
                          ),
                          null,
                        )
                      }
                      seekPos = null
                    },
                    enabled = canOperate,
                    modifier = Modifier.weight(1f),
                  )
                }
              }
              if (canOperate) {
                Row(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  if (!imageOnAir) {
                  OutlinedButton(
                    onClick = {
                      val target =
                        (clock.mediaPositionSeconds(video.sessionId, video.currentTimeSeconds) - 10)
                          .coerceAtLeast(0.0)
                      clock.notePendingSeek(video.sessionId, target, video.playing)
                      post(
                        "/api/video",
                        JSONObject().putAll(
                          "action" to "seek",
                          "position" to target,
                          "sessionId" to video.sessionId,
                        ),
                        null,
                      )
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                  ) { Text("−10s", maxLines = 1, color = Color(0xFFF4F1EA)) }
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
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                      .testTag("media_fullscreen_play_pause"),
                  ) {
                    Icon(
                      if (video.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                      contentDescription = stringResource(
                        if (video.playing) R.string.no_air_bar_pause_cd
                        else R.string.no_air_bar_resume_cd
                      ),
                    )
                  }
                  OutlinedButton(
                    onClick = {
                      val target =
                        clock.mediaPositionSeconds(video.sessionId, video.currentTimeSeconds) + 15
                      clock.notePendingSeek(video.sessionId, target, video.playing)
                      post(
                        "/api/video",
                        JSONObject().putAll(
                          "action" to "seek",
                          "position" to target,
                          "sessionId" to video.sessionId,
                        ),
                        null,
                      )
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                  ) { Text("+15s", maxLines = 1, color = Color(0xFFF4F1EA)) }
                  }
                  OutlinedButton(
                    onClick = {
                      fullscreenPreview = false
                      liveConfirm =
                        LiveMediaConfirm.Hide(video.title.ifBlank { context.str(R.string.phase_media) })
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                  ) {
                    Icon(
                      Icons.Rounded.Stop,
                      contentDescription = context.str(R.string.media_stop_cd),
                      tint = Color(0xFFF4F1EA),
                    )
                  }
                }
                if (!imageOnAir) Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(
                    Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = stringResource(R.string.media_volume_cd),
                    tint = Color(0xFFF4F1EA),
                  )
                  var vol by remember(video.sessionId) { mutableStateOf<Float?>(null) }
                  var volHold by remember(video.sessionId) {
                    mutableStateOf<Pair<Float, Long>?>(null)
                  }
                  LaunchedEffect(video.volume, volHold) {
                    val hold = volHold ?: return@LaunchedEffect
                    if (kotlin.math.abs(video.volume - hold.first) <= 1f ||
                      System.currentTimeMillis() - hold.second > 4_000L
                    ) volHold = null
                  }
                  Slider(
                    value = vol ?: volHold?.first ?: video.volume.toFloat().coerceIn(0f, 100f),
                    onValueChange = { vol = it },
                    onValueChangeFinished = {
                      vol?.let { v ->
                        volHold = v to System.currentTimeMillis()
                        post(
                          "/api/video",
                          JSONObject().putAll(
                            "action" to "volume",
                            "volume" to v.toInt(),
                            "sessionId" to video.sessionId,
                          ),
                          null,
                        )
                      }
                      vol = null
                    },
                    valueRange = 0f..100f,
                    enabled = canOperate,
                    modifier = Modifier.weight(1f),
                  )
                  Text(
                    "${(vol ?: volHold?.first ?: video.volume.toFloat()).toInt()}%",
                    color = Color(0xFFF4F1EA),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                  )
                }
              }
            } else {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                if (sel.durationSeconds > 0) {
                  Text(
                    fmt(sel.durationSeconds),
                    color = Color(0xFFF4F1EA),
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                  )
                }
                Spacer(Modifier.weight(1f))
                if (canOperate) {
                  Button(
                    onClick = {
                      fullscreenPreview = false
                      if (anyOnAir) {
                        liveConfirm = LiveMediaConfirm.Swap(
                          video.title.ifBlank { context.str(R.string.phase_media) },
                          sel,
                        )
                      } else {
                        playItem(sel)
                      }
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                      .testTag("media_fullscreen_show"),
                  ) { Text(context.str(R.string.media_show_obs)) }
                }
              }
            }
          }
        }
      }
      }
    }
  }

  details?.let { item ->
    ModalBottomSheet(
      onDismissRequest = { details = null },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
      LocalizedSheetContent(context) {
      Column(
        Modifier.fillMaxWidth().sheetCap().imePadding().verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        SheetHeaderRow(
          context = context,
          eyebrow =
            if (item.isImage) context.str(R.string.media_image_eyebrow)
            else context.str(R.string.media_eyebrow),
          title = item.title.ifBlank { item.name },
          onClose = { details = null },
          closeTestTag = "media_detail_close_button",
          // Identidade da mídia não corta com reticências.
          titleMaxLines = 6,
        )
        Box(
          Modifier.fillMaxWidth().height(210.dp)
            .clip(RoundedCornerShape(PanelRadius.card))
            .background(MediaStageBg)
        ) {
          MediaPreviewImage(host, item)
          if (!item.isImage) {
            Surface(
              shape = RoundedCornerShape(PanelRadius.pill),
              color = MaterialTheme.colorScheme.primary,
              contentColor = bestOnColor(MaterialTheme.colorScheme.primary),
              modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
            ) {
              Row(
                Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
              ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(
                  if (item.durationSeconds > 0) fmt(item.durationSeconds) else context.str(R.string.media_eyebrow),
                  fontWeight = FontWeight.Bold,
                  fontSize = 12.sp,
                )
              }
            }
          }
        }
        if (item.partTitle.isNotBlank()) Text(item.partTitle)
        Text(if (item.available) context.str(R.string.media_local_copy_ready) else context.str(R.string.media_online_only))
        if (item.durationSeconds > 0) Text(context.str(R.string.media_duration, fmt(item.durationSeconds)))
        if (canOperate) {
          val itemOnAir = anyOnAir && mediaItemMatchesOnAir(video.sourceId, item)
          val itemTitleOn = displayTitleOnAir
          val itemCanTitle = itemTitleOn || (item.isImage && item.available)
          Button(
            onClick = {
              details = null
              when {
                itemOnAir -> liveConfirm = LiveMediaConfirm.Hide(video.title.ifBlank { context.str(R.string.phase_media) })
                anyOnAir -> liveConfirm = LiveMediaConfirm.Swap(video.title.ifBlank { context.str(R.string.phase_media) }, item)
                else -> playItem(item)
              }
            },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
          ) {
            Text(
              when {
                itemOnAir -> context.str(R.string.media_on_air_hide)
                anyOnAir -> context.str(R.string.media_update_obs)
                else -> context.str(R.string.media_show_obs)
              }
            )
          }
          OutlinedButton(
            onClick = {
              selectedKey = item.key
              toggleMediaTitle(item)
              details = null
            },
            enabled = itemCanTitle,
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
          ) {
            Text(
              when {
                itemTitleOn -> context.str(R.string.media_title_visible)
                !item.isImage -> context.str(R.string.media_title_images_only)
                else -> context.str(R.string.media_show_title)
              }
            )
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
              onClick = { editorTarget = item; details = null; showEditor = true },
              shape = RoundedCornerShape(PanelRadius.button),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) { Text(context.str(R.string.common_edit)) }
            OutlinedButton(
              onClick = { deleteTarget = item; details = null },
              enabled = mediaCanDelete(item),
              shape = RoundedCornerShape(PanelRadius.button),
              colors = ButtonDefaults.outlinedButtonColors(contentColor = ext.wine),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) { Text(context.str(R.string.common_delete)) }
          }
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
        onNotice(context.str(R.string.media_saved))
        findSavedMedia(allItems, edited, url)?.let { selectedKey = it.key }
          ?: run { selectedKey = edited?.sourceId?.ifBlank { null } ?: selectedKey }
      },
      onDismiss = { showEditor = false },
      previewContent = { draft -> MediaPreviewImage(host, draft) },
    )
  }

  if (showOverview) {
    MediaOverviewSheet(
      items = allItems,
      selectedKey = selected?.key,
      canOperate = canOperate,
      anyOnAir = anyOnAir,
      titleVisibleOnAir = displayTitleOnAir,
      isOnAir = { item -> anyOnAir && mediaItemMatchesOnAir(video.sourceId, item) },
      onSelect = { item ->
        selectedKey = item.key
        if (anyOnAir && !mediaItemMatchesOnAir(video.sourceId, item)) {
          onNotice(context.str(R.string.media_selected_swap_toast, item.title.ifBlank { item.name }))
        }
      },
      onShow = { item ->
        selectedKey = item.key
        if (anyOnAir && mediaItemMatchesOnAir(video.sourceId, item)) {
          liveConfirm = LiveMediaConfirm.Hide(video.title.ifBlank { context.str(R.string.phase_media) })
        } else if (anyOnAir) {
          liveConfirm = LiveMediaConfirm.Swap(video.title.ifBlank { context.str(R.string.phase_media) }, item)
        } else {
          playItem(item)
        }
      },
      onToggleTitle = { item ->
        selectedKey = item.key
        toggleMediaTitle(item)
      },
      onDetails = { details = it; showOverview = false },
      previewContent = { item -> MediaPreviewImage(host, item) },
      onDismiss = { showOverview = false },
    )
  }

  liveConfirm?.let { pending ->
    when (pending) {
      is LiveMediaConfirm.Hide ->
        AlertDialog(
          onDismissRequest = { liveConfirm = null },
          title = { LocalizedSheetContent(context) { Text(stringResource(R.string.media_hide_confirm_title)) } },
          text = { LocalizedSheetContent(context) { Text(stringResource(R.string.media_hide_confirm_body, pending.currentTitle)) } },
          confirmButton = {
            LocalizedSheetContent(context) {
            TextButton(
              onClick = {
                liveConfirm = null
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                post("/api/video", JSONObject().put("action", "stop"), context.str(R.string.media_hidden))
              }
            ) { Text(context.str(R.string.home_hide), color = ext.wine) }
            }
          },
          dismissButton = {
            LocalizedSheetContent(context) {
            TextButton(onClick = { liveConfirm = null }) { Text(context.str(R.string.common_cancel)) }
            }
          },
        )
      is LiveMediaConfirm.Swap ->
        AlertDialog(
          onDismissRequest = { liveConfirm = null },
          title = { LocalizedSheetContent(context) { Text(stringResource(R.string.media_swap_confirm_title)) } },
          text = {
            LocalizedSheetContent(context) {
            Text(
              stringResource(
                R.string.media_swap_confirm_body,
                pending.currentTitle,
                pending.item.title.ifBlank { pending.item.name },
              )
            )
            }
          },
          confirmButton = {
            LocalizedSheetContent(context) {
            TextButton(
              onClick = {
                liveConfirm = null
                playItem(pending.item)
              }
            ) { Text(context.str(R.string.media_update)) }
            }
          },
          dismissButton = {
            LocalizedSheetContent(context) {
            TextButton(onClick = { liveConfirm = null }) { Text(context.str(R.string.common_cancel)) }
            }
          },
        )
    }
  }

  deleteTarget?.let { item ->
    AlertDialog(
      onDismissRequest = { if (!deleting) deleteTarget = null },
      title = { LocalizedSheetContent(context) { Text(context.str(R.string.media_delete_q)) } },
      text = {
        LocalizedSheetContent(context) {
        Text(
          context.str(R.string.media_delete_body, item.title.ifBlank { item.name }) +
            if (item.sourceId.isNotBlank()) context.str(R.string.media_delete_official_note)
            else ""
        )
        }
      },
      confirmButton = {
        LocalizedSheetContent(context) {
        TextButton(
          enabled = !deleting,
          onClick = {
            deleting = true
            scope.launch {
              operatePost("/api/media", mediaDeleteBody(item), 30_000)
                .onSuccess {
                  deleting = false; deleteTarget = null; selectedKey = null
                  haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                  onNotice(context.str(R.string.media_deleted))
                }
                .onFailure {
                  deleting = false
                  onNotice(it.userMessage(context, R.string.media_delete_failed))
                }
            }
          },
        ) {
          Text(
            if (deleting) stringResource(R.string.media_deleting)
            else context.str(R.string.common_delete),
            color = ext.wine,
          )
        }
        }
      },
      dismissButton = {
        LocalizedSheetContent(context) {
        TextButton(enabled = !deleting, onClick = { deleteTarget = null }) {
          Text(context.str(R.string.common_cancel))
        }
        }
      },
    )
  }
}
